package dev.nguekwang.camera

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The single place that decides what folders and files are called.
 * Event folders: yyyyMMdd_{event-name}, e.g. 20261213_trip-to-kyoto.
 */
object FileNaming {
    const val PHOTO_MIME = "image/jpeg"
    const val VIDEO_MIME = "video/mp4"

    private val day = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")
    private val unsafe = Regex("""[\\/:*?"<>|\x00-\x1F]""")
    private val spaces = Regex("""\s+""")

    /** Turns what the user typed into a folder-safe event name, or null if nothing is left. */
    fun eventName(typed: String): String? =
        typed.trim().replace(unsafe, "").replace(spaces, "-").trim('-', '.').ifEmpty { null }

    fun eventFolder(name: String, date: LocalDate = LocalDate.now()): String =
        "${day.format(date)}_$name"

    fun photoName(now: LocalDateTime = LocalDateTime.now()): String =
        "IMG_${stamp.format(now)}.jpg"

    fun videoName(now: LocalDateTime = LocalDateTime.now()): String =
        "VID_${stamp.format(now)}.mp4"

    fun snapName(now: LocalDateTime = LocalDateTime.now()): String =
        "SNAP_${stamp.format(now)}.jpg"
}
