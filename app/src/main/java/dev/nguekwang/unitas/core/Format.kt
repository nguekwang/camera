package dev.nguekwang.unitas.core

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import java.util.Locale

object Format {
    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = bytes / 1024.0
        var i = 0
        while (v >= 1024 && i < units.size - 1) {
            v /= 1024
            i++
        }
        return if (v >= 100) String.format(Locale.US, "%.0f %s", v, units[i]) else String.format(Locale.US, "%.1f %s", v, units[i])
    }

    /**
     * Every length and position in the app (the recording timer, the music and video players,
     * the lists, the movie editor): 00:05 under an hour, 1:02:03 from an hour. It is Media3's
     * own text, so the video player's time bar shows the same.
     */
    @OptIn(UnstableApi::class)
    fun duration(ms: Long): String = Util.getStringForTime(ms.coerceAtLeast(0))

    /** Every date and time in the app: YYYY/MM/DD HH:MM:SS, 24-hour. */
    fun date(ms: Long): String =
        dev.nguekwang.unitas.Fixed.dateTime(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), java.time.ZoneId.systemDefault()))
}
