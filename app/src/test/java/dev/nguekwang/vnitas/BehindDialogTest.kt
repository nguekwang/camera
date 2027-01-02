package dev.nguekwang.vnitas

import android.os.Looper
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.compositionContext
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** While a dialog is open, fons shows only the preview behind it; the controls are back once it closes. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class BehindDialogTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val controls = listOf(
        R.id.sub_tabs, R.id.header, R.id.ratio_button, R.id.zoom_label, R.id.audio_panel,
        R.id.controls_area, R.id.shutter_row, R.id.tabs, R.id.notice,
    )

    private fun idle() = repeat(5) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }

    private fun MainActivity.assertAlpha(alpha: Float) =
        controls.forEach { assertEquals(resources.getResourceEntryName(it), alpha, findViewById<View>(it).alpha) }

    @Before fun setUp() {
        shadowOf(app).setComponentNameAndServiceForBindService(
            android.content.ComponentName(app, PlaybackService::class.java), android.os.Binder(),
        )
    }

    @Test fun platformDialogsHideTheControlsUntilTheLastCloses() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        idle()
        activity.assertAlpha(1f)
        val first = AlertDialog.Builder(activity).setMessage("a").showQuietly()
        val second = AlertDialog.Builder(activity).setMessage("b").showQuietly()
        idle()
        activity.assertAlpha(0f)
        second.dismiss()
        idle()
        activity.assertAlpha(0f)
        first.cancel()
        idle()
        activity.assertAlpha(1f)
        controller.pause().stop().destroy()
    }

    @Test fun theCrashLogHidesTheControls() {
        java.io.File(app.filesDir, "last-crash.txt").writeText("crash\n at line\n".repeat(200))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        controller.get().assertAlpha(0f)
        ShadowDialog.getLatestDialog().dismiss()
        idle()
        controller.get().assertAlpha(1f)
        controller.pause().stop().destroy()
    }

    @Test fun theEventNameDialogHidesTheControls() {
        val clock = OwnClock()
        fun settle() = repeat(5) {
            Snapshot.sendApplyNotifications()
            idle()
            clock.frame()
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        activity.window.decorView.compositionContext = clock.recomposer
        controller.start().postCreate(null).resume().visible()
        settle()
        @Suppress("UNCHECKED_CAST")
        val prompt = MainActivity::class.java.getDeclaredField("eventPrompt").apply { isAccessible = true }
            .get(activity) as MutableState<((String) -> Unit)?>
        prompt.value = {}
        settle()
        assertNotNull("the dialog is open", ShadowDialog.getLatestDialog())
        activity.assertAlpha(0f)
        prompt.value = null
        settle()
        activity.assertAlpha(1f)
        controller.pause().stop().destroy()
        clock.stop()
    }
}
