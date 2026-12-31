package dev.nguekwang.camera.ui.settings

import android.content.ClipboardManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The copy buttons put the command text, and nothing else, on the clipboard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CredentialCommandsTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun clipText() = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()

    @Test fun commands() {
        assertEquals("rclone config show b2", CredentialCommands.B2)
        assertEquals("gh auth token", CredentialCommands.GH)
    }

    @Test fun copiesB2Command() {
        copyCommand(context, "B2 key cmd", CredentialCommands.B2)
        assertEquals("rclone config show b2", clipText())
    }

    @Test fun copiesGhCommand() {
        copyCommand(context, "gh key cmd", CredentialCommands.GH)
        assertEquals("gh auth token", clipText())
    }
}
