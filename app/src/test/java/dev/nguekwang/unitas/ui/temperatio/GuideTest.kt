package dev.nguekwang.unitas.ui.temperatio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The guides: a first-time part and a later-times part, install lines per system, links on page names. */
class GuideTest {
    private fun commands(g: Guide) = (g.firstTime + g.laterTimes).flatMap { s -> s.commands.map { it.text } }
    private fun later(g: Guide) = g.laterTimes.flatMap { s -> s.commands.map { it.text } }

    @Test fun b2() {
        val g = Guides.B2
        assertTrue(commands(g).any { it.startsWith("read -rp 'keyID: ' id; read -rsp 'applicationKey: ' key;") && it.contains("rclone config create b2 b2 account=\"\$id\" key=\"\$key\"") })
        assertEquals(listOf("rclone config show b2"), later(g))
        assertEquals("Application Keys" to Guides.B2_KEYS_URL, g.firstTime[0].link)
    }

    @Test fun gh() {
        val g = Guides.GH
        assertTrue("gh auth login --hostname github.com --git-protocol https --web" in commands(g))
        assertEquals(listOf("gh auth token"), later(g))
        assertEquals("Device activation" to Guides.GH_DEVICE_URL, g.firstTime[1].link)
    }

    @Test fun installIsOneStepWithArchThenTermux() {
        listOf(Guides.B2 to listOf("sudo pacman -S rclone", "pkg install rclone"), Guides.GH to listOf("sudo pacman -S github-cli", "pkg install gh")).forEach { (g, cmds) ->
            val step = g.firstTime.single { s -> s.commands.any { it.label != null } }
            assertEquals(listOf("On Arch", "On Termux"), step.commands.map { it.label })
            assertEquals(cmds, step.commands.map { it.text })
        }
    }

    @Test fun everyLinkIsInItsText() {
        listOf(Guides.B2, Guides.GH).forEach { g ->
            assertFalse(g.firstTime.isEmpty() || g.laterTimes.isEmpty())
            (g.firstTime + g.laterTimes).forEach { s ->
                assertTrue(s.text.isNotBlank())
                s.link?.let { assertTrue(s.text.contains(it.first)) }
            }
        }
    }
}
