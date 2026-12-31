package dev.nguekwang.vnitas.core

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
     * the lists, the movie editor): always HH:MM:SS, e.g. 00:00:05 and 01:02:03 (AGENTS.md).
     */
    fun duration(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    }

    /** Every date and time in the app: YYYY-MM-DD HH:MM:SS, 24-hour. */
    fun date(ms: Long): String =
        dev.nguekwang.vnitas.Fixed.dateTime(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), java.time.ZoneId.systemDefault()))
}
