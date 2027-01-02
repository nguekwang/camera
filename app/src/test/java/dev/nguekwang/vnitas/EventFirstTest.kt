package dev.nguekwang.vnitas

import android.content.Intent
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** With no event running, fons asks for the folder and the event name as it opens, before any shot. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class EventFirstTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Before fun setUp() {
        shadowOf(app).setComponentNameAndServiceForBindService(
            android.content.ComponentName(app, PlaybackService::class.java), android.os.Binder(),
        )
    }

    /** The camera cannot start here, so it stays not allowed; the ask that follows it is called directly. */
    private fun askEventFirst(activity: MainActivity) {
        val shadow = shadowOf(activity)
        while (shadow.nextStartedActivity != null) Unit
        MainActivity::class.java.getDeclaredMethod("askEventFirst").apply { isAccessible = true }.invoke(activity)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun opensWithTheFolderPickerWhenSaving() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        askEventFirst(controller.get())
        val started = shadowOf(controller.get()).nextStartedActivity
        assertEquals(FolderPickActivity::class.java.name, started?.component?.className)
        controller.pause().stop().destroy()
    }

    @Test fun snapAsksNothing() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.get().getPreferences(android.content.Context.MODE_PRIVATE).edit().putBoolean("snap", true).commit()
        controller.setup()
        shadowOf(Looper.getMainLooper()).idle()
        askEventFirst(controller.get())
        assertNull(shadowOf(controller.get()).nextStartedActivity)
        controller.pause().stop().destroy()
    }
}
