package dev.nguekwang.vnitas

import dev.nguekwang.vnitas.ui.temperatio.updateText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfUpdateTest {
    @Test
    fun newerVersionsAreFound() {
        assertTrue(SelfUpdate.isNewer("1.0.0", "0.18.0"))
        assertTrue(SelfUpdate.isNewer("1.10.0", "1.9.3"))
        assertTrue(SelfUpdate.isNewer("1.0.1", "1.0"))
    }

    @Test
    fun sameOrOlderVersionsAreNot() {
        assertFalse(SelfUpdate.isNewer("1.0.0", "1.0.0"))
        assertFalse(SelfUpdate.isNewer("1.0", "1.0.0"))
        assertFalse(SelfUpdate.isNewer("0.18.0", "1.0.0"))
        assertFalse(SelfUpdate.isNewer("1.0.0", "1.0.0-debug"))
    }

    @Test
    fun theVersionLineSaysHowFarTheUpdateIs() {
        assertEquals("", updateText(null))
        assertEquals(" = latest", updateText(SelfUpdate.Step.Latest))
        assertEquals(" \u2192 v0.81.0 42%", updateText(SelfUpdate.Step.Downloading("0.81.0", 42)))
        assertEquals("\nNo connection", updateText(SelfUpdate.Step.Failed("No connection")))
    }
}
