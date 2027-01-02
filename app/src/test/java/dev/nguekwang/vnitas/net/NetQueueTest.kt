package dev.nguekwang.vnitas.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetQueueTest {
    @Test
    fun theQueueIsReadBackAsItWasWritten() {
        val jobs = listOf(
            NetJob("a", "https://youtu.be/a", "Line\none \"two\"", "Channel", 0, audio = false, b2 = true),
            NetJob("b", "https://example.com/p", "B", "", 2, audio = true, b2 = false),
        )
        assertEquals(jobs, NetJob.ofLine(NetJob.line(jobs)))
    }

    @Test
    fun aQueueThatCannotBeReadIsEmpty() {
        assertEquals(emptyList<NetJob>(), NetJob.ofLine(null))
        assertEquals(emptyList<NetJob>(), NetJob.ofLine("{"))
    }

    @Test
    fun nothingIsToldWhenNothingEnded() {
        assertNull(NetTally().take())
    }

    @Test
    fun oneSavedEntryIsNamedAndMoreAreCounted() {
        val t = NetTally()
        t.add("Talk", null)
        assertEquals("\u2713 Talk" to null, t.take())
        assertNull(t.take())
        t.add("Talk", null)
        t.add("Song", null)
        assertEquals("\u2713 2" to null, t.take())
    }

    @Test
    fun whatFailedIsToldWithItsReason() {
        val t = NetTally()
        t.add("Talk", "Video unavailable")
        assertEquals("! Talk: Video unavailable" to null, t.take())
        t.add("Talk", null)
        t.add("Song", "No network")
        t.add("Game", "Video unavailable")
        assertEquals("\u2713 Talk  ! 2" to "Song: No network\nGame: Video unavailable", t.take())
    }
}
