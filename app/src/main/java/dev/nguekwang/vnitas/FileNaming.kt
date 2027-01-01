package dev.nguekwang.vnitas

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The single place that decides what folders and files are called.
 * The naming convention is not settled yet: change only this file.
 * Event folders are YYYYMMDD_{name}: 20261231_Event. File names are YYYYMMDD_HHMMSS.{ext}:
 * 20261231_172457.jpg (owner, 2027-01-01), with no prefix such as IMG_ and no milliseconds.
 * Two files in the same second get " (1)", " (2)" before the extension, as the system file
 * picker does ([unique]).
 */
object FileNaming {
    const val PHOTO_MIME = "image/jpeg"
    const val VIDEO_MIME = "video/mp4"
    const val AUDIO_MIME = "audio/mp4"
    const val SCREENSHOT_MIME = "image/png"
    const val TEXT_MIME = "text/plain"

    private val day = DateTimeFormatter.ofPattern("uuuuMMdd")
    private val stamp = DateTimeFormatter.ofPattern("uuuuMMdd_HHmmss")
    private val unsafe = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")
    private val spaces = Regex("\\s+")

    /** The typed event name made safe for a folder name, or null if nothing is left. */
    fun eventName(typed: String): String? =
        typed.trim().replace(unsafe, "").replace(spaces, "-").trim('-', '.').ifEmpty { null }

    fun eventFolder(name: String, date: LocalDate = LocalDate.now()): String =
        "${day.format(date)}_$name"

    fun photoName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.jpg"

    fun videoName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.mp4"

    fun audioName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.m4a"

    fun screenshotName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.png"

    fun screenRecordName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.mp4"

    fun audioCaptureName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.m4a"

    /** A finished work from the studio (image, music or video); the kind shows in the extension. */
    @Suppress("UNUSED_PARAMETER")
    fun creationName(kind: String, extension: String, now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.$extension"

    /** A document (OCR) shot: {time}.jpg, and {time}.txt beside it for the text read from it. */
    fun documentName(now: LocalDateTime = LocalDateTime.now()): String =
        stamp.format(now)

    fun snapName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.jpg"

    fun snapVideoName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.mp4"

    fun snapAudioName(now: LocalDateTime = LocalDateTime.now()): String =
        "${stamp.format(now)}.m4a"

    private val stamped = Regex("\\d{8}_\\d{6}( \\(\\d+\\))?\\.\\w+")

    /** Whether the app gave this name: YYYYMMDD_HHMMSS.{ext}, with or without " (n)". */
    fun isStamped(name: String): Boolean = stamped.matches(name)

    /** [name], or "{base} (n).{ext}" with the smallest n that [taken] does not hold. */
    fun unique(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 1
        while (taken("$base ($n)$ext")) n++
        return "$base ($n)$ext"
    }
}
