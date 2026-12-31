package dev.nguekwang.vnitas.core

/** What kind of media a file is, decided by its extension. */
enum class MediaKind(val code: Int, val label: String) {
    VIDEO(1, "Videos"),
    AUDIO(2, "Music"),
    IMAGE(3, "Photos"),
    OTHER(0, "Other");

    companion object {
        fun fromCode(code: Int): MediaKind = entries.firstOrNull { it.code == code } ?: OTHER
    }
}

object MediaTypes {
    val VIDEO_EXT = setOf("mp4", "mkv", "mov", "avi", "webm", "m4v", "ts")
    val AUDIO_EXT = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus")
    val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "avif")
    val SUBTITLE_EXT = setOf("srt", "vtt", "ass", "ssa", "ttml")

    fun extension(path: String): String {
        val name = path.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        return if (dot <= 0 || dot == name.length - 1) "" else name.substring(dot + 1).lowercase()
    }

    fun kindOf(path: String, contentType: String? = null): MediaKind {
        val ext = extension(path)
        return when {
            ext in VIDEO_EXT -> MediaKind.VIDEO
            ext in AUDIO_EXT -> MediaKind.AUDIO
            ext in IMAGE_EXT -> MediaKind.IMAGE
            contentType != null && contentType.startsWith("video/") -> MediaKind.VIDEO
            contentType != null && contentType.startsWith("audio/") -> MediaKind.AUDIO
            contentType != null && contentType.startsWith("image/") -> MediaKind.IMAGE
            else -> MediaKind.OTHER
        }
    }

    /** MIME type to hand to the player when the extension alone is ambiguous. */
    fun playerMimeType(path: String): String? = when (extension(path)) {
        "ts" -> "video/mp2t"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "opus", "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        else -> null
    }

    fun subtitleMimeType(path: String): String? = when (extension(path)) {
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        "ttml" -> "application/ttml+xml"
        else -> null
    }

    /** "a/b/c.mp3" -> "a/b/" ; "c.mp3" -> "". */
    fun parentOf(path: String): String {
        val trimmed = path.trimEnd('/')
        val i = trimmed.lastIndexOf('/')
        return if (i < 0) "" else trimmed.substring(0, i + 1)
    }

    /** "a/b/c.mp3" -> "c.mp3" ; "a/b/" -> "b". */
    fun nameOf(path: String): String = path.trimEnd('/').substringAfterLast('/')

    /** Every folder above a file: "a/b/c.mp3" -> ["a/", "a/b/"]. */
    fun ancestors(path: String): List<String> {
        val out = ArrayList<String>()
        var i = path.indexOf('/')
        while (i >= 0 && i < path.length - 1) {
            out.add(path.substring(0, i + 1))
            i = path.indexOf('/', i + 1)
        }
        if (path.endsWith('/') && path.isNotEmpty()) out.add(path)
        return out.distinct()
    }

    /** Percent-encodes each segment for a B2 download URL, keeping "/". */
    fun encodePath(path: String): String = path.split('/').joinToString("/") { seg ->
        buildString {
            for (b in seg.toByteArray(Charsets.UTF_8)) {
                val c = b.toInt() and 0xff
                val ch = c.toChar()
                if (ch.isLetterOrDigit() && c < 0x80 || ch in "-._~") append(ch)
                else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
            }
        }
    }
}
