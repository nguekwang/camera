package dev.nguekwang.unitas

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
}
