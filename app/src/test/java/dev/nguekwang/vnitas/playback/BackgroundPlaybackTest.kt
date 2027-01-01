package dev.nguekwang.vnitas.playback

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.ui.video.AppPlayer
import dev.nguekwang.vnitas.ui.video.VideoPlayerActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Videos and snaps play on in the background, and an update does not cut playback that waits. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class BackgroundPlaybackTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun waitingForTheNetworkCountsAsUnderWay() {
        val player = AppPlayer.build(app)
        Playing.watch(player)
        player.setMediaSource(SilenceMediaSource(60_000_000))
        player.prepare()
        player.play()
        idle()
        assertEquals(Player.STATE_BUFFERING, player.playbackState)
        assertFalse(player.isPlaying)
        assertTrue(Playing.any)
        player.pause()
        idle()
        assertFalse(Playing.any)
        player.play()
        idle()
        assertTrue(Playing.any)
        Playing.forget(player)
        player.release()
        assertFalse(Playing.any)
    }

    @Test fun theServiceHoldsTheScreensSessionUntilItCloses() {
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        val service = controller.get()
        val binder = service.onBind(Intent(PlaybackService.ACTION_SCREEN))
        assertNotNull(binder)
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlaybackService::class.java), binder)

        val player = AppPlayer.build(app)
        player.setMediaItem(MediaItem.fromUri("file:///none.mp4"))
        val playback = ScreenPlayback(app, player, VideoPlayerActivity::class.java)
        idle()
        assertTrue(service.sessions.any { it.player === player })
        // Other apps and the app's music controls still get the music's session.
        val music = service.onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            "test", 0, 0, 0, 0, false, android.os.Bundle.EMPTY, false))
        assertFalse(music!!.player === player)

        // Playing makes the service a foreground service, which is what keeps it playing behind other apps.
        assertNull(shadowOf(service).lastForegroundNotification)
        player.setMediaSource(SilenceMediaSource(60_000_000))
        player.prepare()
        player.play()
        idle()
        assertNotNull(shadowOf(service).lastForegroundNotification)
        assertFalse(shadowOf(service).isForegroundStopped)

        playback.close()
        playback.close()
        player.release()
        idle()
        assertTrue(service.sessions.none { it.id.startsWith("screen-") })
        controller.destroy()
    }
}
