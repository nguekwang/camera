package dev.nguekwang.unitas.ui.temperatio

import android.content.ClipboardManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The guide's copy buttons put the command text, and nothing else, on the clipboard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CopyCommandTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun clipText() = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()

    @Test fun copiesCommand() {
        copyCommand(context, "command", "gh auth token")
        assertEquals("gh auth token", clipText())
    }
}
