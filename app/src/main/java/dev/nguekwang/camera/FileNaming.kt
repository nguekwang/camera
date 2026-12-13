package dev.nguekwang.camera

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The single place that decides what a photo or video is called.
 * The naming convention is not settled yet: change only this file.
 */
object FileNaming {
    const val PHOTO_MIME = "image/jpeg"
    const val VIDEO_MIME = "video/mp4"

    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS")

    fun photoName(now: LocalDateTime = LocalDateTime.now()): String =
        "IMG_${stamp.format(now)}.jpg"

    fun videoName(now: LocalDateTime = LocalDateTime.now()): String =
        "VID_${stamp.format(now)}.mp4"
}
