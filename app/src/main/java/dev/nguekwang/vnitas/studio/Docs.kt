package dev.nguekwang.vnitas.studio

import android.content.Context
import java.io.File

/**
 * Documents: Markdown, program sources, HTML and SVG written in the officina's documents sub tab.
 *
 * Unlike images, songs and movies, a document is one plain text file kept as it is, under its own
 * name and extension, so the folder can be put under Git as it stands:
 *   studio/doc/{name}.{ext}
 * Program sources and Markdown belong in Git; pictures, movies and sound go to B2.
 */
class DocStore(context: Context) {
    val root: File = File(context.filesDir, "studio/doc").apply { mkdirs() }

    fun list(): List<File> = root.listFiles().orEmpty()
        .filter { it.isFile }
        .sortedByDescending { it.lastModified() }

    fun open(name: String): File? = File(root, name).takeIf { valid(name) && it.isFile }

    fun read(name: String): String? = open(name)?.let { runCatching { it.readText() }.getOrNull() }

    fun write(name: String, text: String): Boolean {
        if (!valid(name)) return false
        return runCatching { File(root, name).writeText(text) }.isSuccess
    }

    /** Makes a new empty file. Returns false if the name is not allowed or is taken. */
    fun create(name: String, text: String = ""): Boolean {
        if (!valid(name)) return false
        val f = File(root, name)
        if (f.exists()) return false
        return runCatching { f.writeText(text) }.isSuccess
    }

    fun rename(from: String, to: String): Boolean {
        if (!valid(from) || !valid(to) || from == to) return false
        val target = File(root, to)
        if (target.exists()) return false
        return File(root, from).renameTo(target)
    }

    fun duplicate(name: String): String? {
        val src = open(name) ?: return null
        val base = src.nameWithoutExtension
        val ext = src.extension.let { if (it.isEmpty()) "" else ".$it" }
        val copy = generateSequence(2) { it + 1 }.map { "$base $it$ext" }.first { !File(root, it).exists() }
        return if (runCatching { src.copyTo(File(root, copy)) }.isSuccess) copy else null
    }

    fun delete(name: String): Boolean = open(name)?.delete() ?: false

    companion object {
        /** A file name only: no folders, nothing hidden, no characters a file system refuses. */
        fun valid(name: String): Boolean =
            name.isNotBlank() && name.length <= 200 && !name.startsWith(".") &&
                name.none { it == '/' || it == '\\' || it == '\u0000' || it == ':' || it == '*' || it == '?' || it == '"' || it == '<' || it == '>' || it == '|' }

        /** The text of [file] if the document editor can hold it: a known text extension, not too long, no binary. */
        fun textOf(file: File): String? {
            if (!DocLang.known(file.name) || !file.isFile || file.length() > MAX_TEXT) return null
            return runCatching { file.readText() }.getOrNull()?.takeIf { '\u0000' !in it }
        }

        const val MAX_TEXT = 1_000_000L

        /** A name for a new document: the date and time with the extension, safe for every file system. */
        fun defaultName(ext: String): String =
            dev.nguekwang.vnitas.FileNaming.creationName("document", ext)
    }
}

/** What a file holds, from its extension: how it is highlighted and whether it has a preview. */
enum class DocLang(val extensions: List<String>, val preview: Boolean = false) {
    MARKDOWN(listOf("md", "markdown"), preview = true),
    HTML(listOf("html", "htm"), preview = true),
    SVG(listOf("svg"), preview = true),
    XML(listOf("xml")),
    CSS(listOf("css")),
    JSON(listOf("json")),
    YAML(listOf("yaml", "yml")),
    TOML(listOf("toml", "ini", "conf")),
    KOTLIN(listOf("kt", "kts")),
    JAVA(listOf("java")),
    JS(listOf("js", "mjs", "ts", "tsx", "jsx")),
    PYTHON(listOf("py")),
    RUST(listOf("rs")),
    GO(listOf("go")),
    C(listOf("c", "h", "cpp", "cc", "hpp", "cxx")),
    SHELL(listOf("sh", "bash", "zsh")),
    SQL(listOf("sql")),
    PLAIN(listOf("txt"));

    companion object {
        /** Whether [name] has one of the extensions the editor is made for. */
        fun known(name: String): Boolean = name.substringAfterLast('.', "").lowercase().let { ext -> entries.any { ext in it.extensions } }

        fun of(name: String): DocLang {
            val ext = name.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { ext in it.extensions } ?: PLAIN
        }

        /** The language a code block names: by its extension ("kt") or its name ("kotlin"). */
        fun named(name: String): DocLang = when (val n = name.lowercase()) {
            "javascript", "typescript" -> JS
            else -> entries.firstOrNull { it.name.lowercase() == n || n in it.extensions } ?: PLAIN
        }

        /** Extensions offered when a new document is made, most used first. */
        val NEW = listOf("md", "html", "svg", "kt", "py", "js", "rs", "sh", "json", "txt")
    }
}
