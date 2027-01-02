package dev.nguekwang.vnitas

import android.content.Intent
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.playback.PlaybackService
import dev.nguekwang.vnitas.ui.video.VideoPlayerActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Starts the real components once, to catch crashes at start-up (no device here). */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class SmokeTest {
    @Test fun mainActivityStartsAndDrawsHome() {
        // Robolectric does not bind real services; hand it a component name so the
        // MediaController's connection attempt fails quietly as it would without a service.
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app).setComponentNameAndServiceForBindService(
            android.content.ComponentName(app, PlaybackService::class.java), android.os.Binder(),
        )
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(controller.get().window.decorView)
        controller.pause().stop().destroy()
    }

    /** Every bottom tab opens on the one screen and goes back to fons (0.35.0 closed on temperatio). */
    @Test fun everyTabOpens() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app).setComponentNameAndServiceForBindService(
            android.content.ComponentName(app, PlaybackService::class.java), android.os.Binder(),
        )
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val show = MainActivity::class.java.getDeclaredMethod("showTab", Tab::class.java).apply { isAccessible = true }
        for (tab in listOf(Tab.TEMPERATIO, Tab.HORREA, Tab.INDAGO, Tab.OFFICINA, Tab.FONS, Tab.TEMPERATIO)) {
            show.invoke(controller.get(), tab)
            shadowOf(Looper.getMainLooper()).idle()
            controller.get().window.decorView.let { it.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY)); it.layout(0, 0, 1080, 2400) }
            shadowOf(Looper.getMainLooper()).idle()
            // One tab bar, outside both fons and the Compose screens, under every tab.
            val bar = controller.get().findViewById<android.view.View>(R.id.tabs)
            assertEquals(android.view.View.VISIBLE, bar.visibility)
            assertEquals("the bar is at the bottom on $tab", (bar.parent as android.view.View).height, bar.bottom)
            assertTrue("the bar has a height on $tab", bar.height > 0)
            val current = MainActivity::class.java.getDeclaredField("tab").apply { isAccessible = true }
                .get(controller.get()) as kotlinx.coroutines.flow.MutableStateFlow<*>
            assertEquals(tab, current.value)
        }
        // The Compose screens lie over the bar and leave its place free: a touch there reaches the bar.
        val root = controller.get().window.decorView
        val bar = controller.get().findViewById<android.view.View>(R.id.tabs)
        val at = IntArray(2).also(bar::getLocationInWindow)
        val now = android.os.SystemClock.uptimeMillis()
        for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            android.view.MotionEvent.obtain(now, now + 20, action, root.width * 1.5f / Tab.entries.size, at[1] + bar.height / 2f, 0)
                .let { root.dispatchTouchEvent(it); it.recycle() }
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a touch on the second tab", Tab.entries[1], (MainActivity::class.java.getDeclaredField("tab")
            .apply { isAccessible = true }.get(controller.get()) as kotlinx.coroutines.flow.MutableStateFlow<*>).value)
        controller.pause().stop().destroy()
    }

    @Test fun playbackServiceCreatesSessionAndStops() {
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(service.onGetSession(androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            "test", 0, 0, 0, 0, false, android.os.Bundle.EMPTY, false)))
        service.onDestroy()
    }

    @Test fun videoPlayerShowsErrorForUnknownFile() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), VideoPlayerActivity::class.java)
            .putExtra(VideoPlayerActivity.EXTRA_PATH, "missing/clip.mp4")
        val controller = Robolectric.buildActivity(VideoPlayerActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }
}
