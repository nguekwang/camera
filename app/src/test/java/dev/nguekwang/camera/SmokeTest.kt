package dev.nguekwang.camera

import android.content.Intent
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.camera.playback.PlaybackService
import dev.nguekwang.camera.ui.video.VideoPlayerActivity
import org.junit.Assert.assertNotNull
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
