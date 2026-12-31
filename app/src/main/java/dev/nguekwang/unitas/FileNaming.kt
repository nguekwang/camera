package dev.nguekwang.unitas

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The single place that decides what folders and files are called.
 * The naming convention is not settled yet: change only this file.
 * Dates are YYYY-MM-DD (AGENTS.md). File names cannot hold ":" or a space, so the time is
 * HH-MM-SS after an underscore: 2026-12-31_Event, IMG_2026-12-31_17-24-57_123.jpg.
 */
object FileNaming {
    const val PHOTO_MIME = "image/jpeg"
    const val VIDEO_MIME = "video/mp4"
    const val AUDIO_MIME = "audio/mp4"
    const val SCREENSHOT_MIME = "image/png"
    const val TEXT_MIME = "text/plain"

    private val day = DateTimeFormatter.ofPattern("uuuu-MM-dd")
    private val stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss_SSS")
    private val unsafe = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")
    private val spaces = Regex("\\s+")

    /** The typed event name made safe for a folder name, or null if nothing is left. */
    fun eventName(typed: String): String? =
        typed.trim().replace(unsafe, "").replace(spaces, "-").trim('-', '.').ifEmpty { null }

    fun eventFolder(name: String, date: LocalDate = LocalDate.now()): String =
        "${day.format(date)}_$name"

    fun photoName(now: LocalDateTime = LocalDateTime.now()): String =
        "IMG_${stamp.format(now)}.jpg"

    fun videoName(now: LocalDateTime = LocalDateTime.now()): String =
        "VID_${stamp.format(now)}.mp4"

    fun audioName(now: LocalDateTime = LocalDateTime.now()): String =
        "REC_${stamp.format(now)}.m4a"

    fun screenshotName(now: LocalDateTime = LocalDateTime.now()): String =
        "SHOT_${stamp.format(now)}.png"

    fun screenRecordName(now: LocalDateTime = LocalDateTime.now()): String =
        "SCR_${stamp.format(now)}.mp4"

    fun audioCaptureName(now: LocalDateTime = LocalDateTime.now()): String =
        "CAP_${stamp.format(now)}.m4a"

    /** A finished work from the studio: ART_ (image), MUS_ (music) or MV_ (video). */
    fun creationName(kind: String, extension: String, now: LocalDateTime = LocalDateTime.now()): String {
        val prefix = when (kind) {
            "image" -> "ART"
            "music" -> "MUS"
            else -> "MV"
        }
        return "${prefix}_${stamp.format(now)}.$extension"
    }

    /** A document (OCR) shot: DOC_{time}.jpg, and DOC_{time}.txt beside it for the text read from it. */
    fun documentName(now: LocalDateTime = LocalDateTime.now()): String =
        "DOC_${stamp.format(now)}"

    fun snapName(now: LocalDateTime = LocalDateTime.now()): String =
        "SNAP_${stamp.format(now)}.jpg"

    fun snapVideoName(now: LocalDateTime = LocalDateTime.now()): String =
        "SNAP_${stamp.format(now)}.mp4"

    fun snapAudioName(now: LocalDateTime = LocalDateTime.now()): String =
        "SNAP_${stamp.format(now)}.m4a"
}
