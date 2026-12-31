package dev.nguekwang.unitas.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The guides: a first-time part and a later-times part, and no key inside any command. */
class GuideTest {
    private fun commands(g: Guide) = (g.firstTime + g.laterTimes).mapNotNull { it.command }

    @Test fun b2() {
        val g = Guides.B2
        assertTrue(commands(g).any { it.startsWith("read -rp 'keyID: ' id; read -rsp 'applicationKey: ' key;") && it.contains("rclone config create b2 b2 account=\"\$id\" key=\"\$key\"") })
        assertEquals(listOf("rclone config show b2"), g.laterTimes.mapNotNull { it.command })
    }

    @Test fun gh() {
        val g = Guides.GH
        assertTrue("gh auth login --hostname github.com --git-protocol https --web" in commands(g))
        assertEquals(listOf("gh auth token"), g.laterTimes.mapNotNull { it.command })
    }

    @Test fun everyStepHasText() {
        listOf(Guides.B2, Guides.GH).forEach { g ->
            assertFalse(g.firstTime.isEmpty() || g.laterTimes.isEmpty())
            (g.firstTime + g.laterTimes).forEach { assertTrue(it.text.isNotBlank()) }
        }
    }
}
