package dev.nguekwang.vnitas.data.local

import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.core.UserError
import dev.nguekwang.vnitas.data.db.KindUsage
import dev.nguekwang.vnitas.data.db.SortOrder
import java.io.File
import java.io.IOException

/** One entry of a folder on this device. */
data class LocalEntry(
    val file: File,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
    /** Number of entries inside a folder (-1 when it cannot be read). */
    val children: Int,
) {
    val name: String get() = file.name
    val path: String get() = file.absolutePath
    val kind: MediaKind get() = if (isDir) MediaKind.OTHER else MediaTypes.kindOf(file.name)
}

/** Progress of a copy or move: bytes done out of bytes in total. */
fun interface Progress {
    fun update(done: Long, total: Long)
}

/**
 * File operations on the device's own storage (java.io.File). Every call
 * blocks: run it on Dispatchers.IO. Names that already exist are never
 * overwritten: a copy gets " (1)", " (2)" ... before its extension.
 */
object LocalFiles {

    fun list(dir: File, showHidden: Boolean, sort: SortOrder): List<LocalEntry> {
        val files = dir.listFiles() ?: throw UserError("Cannot read this folder")
        val entries = files.asSequence()
            .filter { showHidden || !it.name.startsWith(".") }
            .map { f ->
                val isDir = f.isDirectory
                LocalEntry(
                    file = f,
                    isDir = isDir,
                    size = if (isDir) 0L else f.length(),
                    modified = f.lastModified(),
                    children = if (isDir) f.list()?.count { showHidden || !it.startsWith(".") } ?: -1 else 0,
                )
            }
            .toList()
        val byName = compareBy<LocalEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val order: Comparator<LocalEntry> = when (sort) {
            SortOrder.NAME -> byName
            SortOrder.NEWEST -> compareByDescending<LocalEntry> { it.modified }.then(byName)
            SortOrder.OLDEST -> compareBy<LocalEntry> { it.modified }.then(byName)
            SortOrder.LARGEST -> compareByDescending<LocalEntry> { it.size }.then(byName)
            SortOrder.SMALLEST -> compareBy<LocalEntry> { it.size }.then(byName)
        }
        // Folders first, as in most file managers.
        return entries.sortedWith(compareBy<LocalEntry> { !it.isDir }.then(order))
    }

    /** How many files of each kind are under [roots], and their size. Folders that cannot be read count as empty. */
    fun usage(roots: List<File>, stopped: () -> Boolean = { false }): List<KindUsage> {
        val count = HashMap<Int, Int>()
        val bytes = HashMap<Int, Long>()
        for (root in roots) for (f in root.walkTopDown()) {
            if (stopped()) break
            if (!f.isFile) continue
            val kind = MediaTypes.kindOf(f.name).code
            count[kind] = (count[kind] ?: 0) + 1
            bytes[kind] = (bytes[kind] ?: 0) + f.length()
        }
        return count.keys.map { KindUsage(it, count.getValue(it), bytes.getValue(it)) }
    }

    /** Checks a name typed by the user for a file or folder. */
    fun checkName(name: String) {
        if (name.isBlank() || name == "." || name == ".." || name.contains('/') || name.contains('\u0000')) {
            throw UserError("This name cannot be used")
        }
        if (name.toByteArray(Charsets.UTF_8).size > 255) throw UserError("This name is too long")
    }

    fun createFolder(parent: File, name: String): File {
        checkName(name)
        val dir = File(parent, name)
        if (dir.exists()) throw UserError("Something with this name is already here")
        if (!dir.mkdir()) throw UserError("Cannot create the folder here")
        return dir
    }

    fun rename(file: File, newName: String): File {
        checkName(newName)
        if (newName == file.name) return file
        val target = File(file.parentFile, newName)
        // A change of case only ("a.jpg" -> "A.jpg") is allowed on case-insensitive storage.
        if (target.exists() && !target.name.equals(file.name, ignoreCase = true)) {
            throw UserError("Something with this name is already here")
        }
        if (!file.renameTo(target)) throw UserError("Cannot rename ${file.name}")
        return target
    }

    /** Deletes files and folders (with everything inside). Returns the files that were removed. */
    fun delete(targets: List<File>): List<File> {
        val removed = ArrayList<File>()
        for (t in targets) {
            val inside = filesIn(t)
            if (!t.deleteRecursively()) throw UserError("Cannot delete ${t.name}")
            removed += inside
        }
        return removed
    }

    /** A name in [dir] that is not taken yet: "a.jpg", "a (1).jpg", "a (2).jpg" ... */
    fun freeName(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var i = 1
        while (f.exists()) f = File(dir, "$base ($i)$ext").also { i++ }
        return f
    }

    fun totalBytes(targets: List<File>): Long =
        targets.sumOf { t -> if (t.isDirectory) t.walkTopDown().filter { it.isFile }.sumOf { it.length() } else t.length() }

    /**
     * Copies or moves [sources] into [destDir]. Returns every file path that
     * changed, old and new (for the media scanner). A move into the folder the
     * file is already in does nothing; a folder cannot go inside itself.
     */
    fun transfer(sources: List<File>, destDir: File, move: Boolean, progress: Progress? = null): List<File> {
        if (!destDir.isDirectory) throw UserError("The destination folder is gone")
        val dest = destDir.canonicalFile
        for (s in sources) {
            if (!s.exists()) throw UserError("${s.name} is gone")
            if (s.isDirectory) {
                val src = s.canonicalFile
                if (dest == src || dest.path.startsWith(src.path + File.separator)) {
                    throw UserError("A folder cannot go inside itself")
                }
            }
        }
        val total = totalBytes(sources)
        var done = 0L
        val counter: (Long) -> Unit = { n -> done += n; progress?.update(done, total) }
        val changed = ArrayList<File>()
        for (s in sources) {
            if (move && s.canonicalFile.parentFile == dest) continue
            val target = freeName(dest, s.name)
            val before = filesIn(s)
            if (move && s.renameTo(target)) {
                // Same volume: a rename is instant.
                changed += before
                changed += filesIn(target)
                counter(totalBytes(listOf(target)))
                continue
            }
            copyTree(s, target, counter)
            changed += filesIn(target)
            if (move) {
                if (!s.deleteRecursively()) throw UserError("Copied, but cannot remove ${s.name} from where it was")
                changed += before
            }
        }
        return changed
    }

    /** The file itself, or every file inside a folder. */
    fun filesIn(f: File): List<File> = if (f.isDirectory) f.walkTopDown().filter { it.isFile }.toList() else listOf(f)

    private fun copyTree(src: File, dst: File, counter: (Long) -> Unit) {
        if (src.isDirectory) {
            if (!dst.mkdirs() && !dst.isDirectory) throw UserError("Cannot create ${dst.name}")
            val children = src.listFiles() ?: throw UserError("Cannot read ${src.name}")
            for (c in children) copyTree(c, File(dst, c.name), counter)
            dst.setLastModified(src.lastModified())
        } else {
            val free = dst.parentFile?.usableSpace ?: 0L
            if (free in 1 until src.length()) throw UserError("Not enough free space")
            try {
                src.inputStream().use { input ->
                    dst.outputStream().use { output ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            counter(n.toLong())
                        }
                    }
                }
            } catch (e: IOException) {
                dst.delete()
                throw UserError("Cannot copy ${src.name}: ${e.message ?: e.javaClass.simpleName}", e)
            }
            dst.setLastModified(src.lastModified())
        }
    }
}
