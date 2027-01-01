package dev.nguekwang.vnitas.studio

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import dev.nguekwang.vnitas.Outputs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Works made from scratch in the studio: images (layers), songs (DTM) and movies (MV).
 *
 * Each work is a folder of its own in the app's storage:
 *   studio/{kind}/{id}/project.json   what the work is (see ImageDoc, Song, Movie)
 *   studio/{kind}/{id}/meta.json      its name and dates
 *   studio/{kind}/{id}/thumb.png      the picture shown in the list
 *   studio/{kind}/{id}/...            its own files (image layers, copied clips)
 * The files are plain JSON, PNG and the media they point to, so a desktop app can open them too.
 * Finished works are written out ("export") through [Outputs.create] into the camera's folders.
 */
enum class StudioKind(val dir: String) { IMAGE("image"), MUSIC("music"), VIDEO("video") }

@Serializable
data class ProjectMeta(val id: String, val name: String, val created: Long, val modified: Long)

class Project(val kind: StudioKind, val dir: File, val meta: ProjectMeta) {
    val json: File get() = File(dir, "project.json")
    val thumb: File get() = File(dir, "thumb.png")
}

class ProjectStore(context: Context, val kind: StudioKind) {
    private val root = File(context.filesDir, "studio/${kind.dir}").apply { mkdirs() }

    fun list(): List<Project> = root.listFiles().orEmpty()
        .filter { it.isDirectory }
        .mapNotNull { open(it.name) }
        .sortedByDescending { it.meta.modified }

    fun open(id: String): Project? {
        val dir = File(root, id)
        val meta = runCatching { json.decodeFromString<ProjectMeta>(File(dir, META).readText()) }.getOrNull() ?: return null
        return Project(kind, dir, meta)
    }

    fun create(name: String): Project {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val dir = File(root, id).apply { mkdirs() }
        val meta = ProjectMeta(id, name, now, now)
        File(dir, META).writeText(json.encodeToString(ProjectMeta.serializer(), meta))
        return Project(kind, dir, meta)
    }

    fun rename(id: String, name: String) {
        val p = open(id) ?: return
        File(p.dir, META).writeText(json.encodeToString(ProjectMeta.serializer(), p.meta.copy(name = name)))
    }

    /** Marks the work as changed now. */
    fun touch(id: String) {
        val p = open(id) ?: return
        File(p.dir, META).writeText(json.encodeToString(ProjectMeta.serializer(), p.meta.copy(modified = System.currentTimeMillis())))
    }

    fun duplicate(id: String, name: String): Project? {
        val p = open(id) ?: return null
        val copy = create(name)
        p.dir.listFiles().orEmpty().filter { it.name != META }.forEach { it.copyRecursively(File(copy.dir, it.name), overwrite = true) }
        return open(copy.meta.id)
    }

    fun delete(id: String): Boolean = File(root, id).deleteRecursively()

    companion object {
        private const val META = "meta.json"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        /** A name for a new work: the date and time, YYYY-MM-DD HH:MM:SS. */
        fun defaultName(): String = dev.nguekwang.vnitas.core.Format.date(System.currentTimeMillis())

        fun saveThumb(project: Project, bitmap: Bitmap) {
            val longSide = maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)
            val scale = minOf(1f, 320f / longSide)
            val small = Bitmap.createScaledBitmap(
                bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true,
            )
            project.thumb.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}

/** Writes a finished work out through the app (event folder or local:// root). Returns the new file, or null. */
object StudioOutput {
    fun write(context: Context, kind: StudioKind, mime: String, extension: String, body: (java.io.OutputStream) -> Unit): Uri? {
        val uri = runCatching { Outputs.create(context, kind.dir, mime, extension) }.getOrNull() ?: return null
        val ok = runCatching { context.contentResolver.openOutputStream(uri)!!.use(body) }.isSuccess
        if (!ok) {
            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
            return null
        }
        return uri
    }

    fun copy(context: Context, kind: StudioKind, mime: String, extension: String, file: File): Uri? =
        write(context, kind, mime, extension) { out -> file.inputStream().use { it.copyTo(out) } }
}
