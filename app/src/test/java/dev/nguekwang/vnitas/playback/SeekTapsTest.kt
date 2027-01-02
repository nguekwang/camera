package dev.nguekwang.vnitas.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** A double tap moves 10 seconds, and 2+n taps move n more times 10 seconds (owner, 2027-01-02). */
class SeekTapsTest {
    private fun total(taps: SeekTaps, forward: Boolean, times: Int, from: Long, gap: Long = 150) =
        (0 until times).sumOf { taps.tap(forward, from + it * gap) }

    @Test fun oneTapMovesNothing() = assertEquals(0L, total(SeekTaps(), true, 1, 1000))

    @Test fun twoTapsMoveTenSeconds() {
        assertEquals(10_000L, total(SeekTaps(), true, 2, 1000))
        assertEquals(-10_000L, total(SeekTaps(), false, 2, 1000))
    }

    @Test fun everyFurtherTapMovesTenMore() {
        assertEquals(30_000L, total(SeekTaps(), true, 4, 1000))
        assertEquals(-40_000L, total(SeekTaps(), false, 5, 1000))
    }

    @Test fun slowTapsAreSingleTaps() = assertEquals(0L, total(SeekTaps(), true, 4, 1000, gap = 301))

    @Test fun theOtherHalfStartsAgain() {
        val taps = SeekTaps()
        assertEquals(10_000L, total(taps, true, 2, 1000))
        assertEquals(0L, taps.tap(false, 1300))
        assertEquals(-10_000L, taps.tap(false, 1450))
    }
}
