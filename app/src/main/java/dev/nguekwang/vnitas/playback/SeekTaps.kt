package dev.nguekwang.vnitas.playback

import androidx.media3.common.C
import androidx.media3.common.Player

/**
 * Taps that move a player in time (owner, 2027-01-02, like YouTube): a double tap on the right
 * half goes 10 seconds on, on the left half 10 seconds back, and every further tap of the run
 * another 10. The first tap of a run moves nothing; it stays what a tap is on that screen.
 * The one rule for music, videos and snaps.
 */
class SeekTaps {
    private var lastAt = 0L
    private var lastForward = false
    private var run = 0

    /** How far the tap at [atMs] (uptime) on the [forward] half moves the player, in milliseconds: 0 for the first of a run. */
    fun tap(forward: Boolean, atMs: Long): Long {
        run = if (run > 0 && forward == lastForward && atMs - lastAt <= GAP_MS) run + 1 else 1
        lastAt = atMs
        lastForward = forward
        return if (run < 2) 0 else if (forward) STEP_MS else -STEP_MS
    }

    companion object {
        const val STEP_MS = 10_000L

        /** The longest wait between two taps of one run: Android's double tap time. */
        const val GAP_MS = 300L
    }
}

/** Moves [ms] on (or back, when negative), never before the start or past the end. */
fun Player.seekBy(ms: Long) {
    val to = (currentPosition + ms).coerceAtLeast(0)
    val end = duration.takeIf { it != C.TIME_UNSET && it > 0 }
    seekTo(if (end != null) to.coerceAtMost(end) else to)
}
