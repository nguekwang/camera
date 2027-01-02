package dev.nguekwang.vnitas.playback

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
import java.time.Duration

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
        val screen = service.sessions.single { it.id.startsWith("screen-") }
        assertEquals("file:///none.mp4", screen.player.currentMediaItem?.localConfiguration?.uri.toString())
        // Other apps and the app's music controls still get the music's session.
        val music = service.onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            "test", 0, 0, 0, 0, false, android.os.Bundle.EMPTY, false))
        assertFalse(music === screen)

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

    /** Reopening the app at once can start the service again before the one before it is gone. */
    @Test fun aNewServiceStartsWhileTheOldOneIsStillThere() {
        val old = Robolectric.buildService(PlaybackService::class.java).create()
        val new = Robolectric.buildService(PlaybackService::class.java).create()
        old.destroy()
        // The old one's end does not take the new one's session with it.
        val music = new.get().onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            "test", 0, 0, 0, 0, false, android.os.Bundle.EMPTY, false))
        assertNotNull(music)
        music!!.player.pause()
        new.destroy()
    }

    /** The phone's media controls never get a missing artist, nor the word "null" from a tag. */
    @Test fun theSessionShowsNoNullArtist() {
        for ((tag, shown) in listOf(null to "", "null" to "", " " to "", "Björk" to "Björk")) {
            val player = AppPlayer.build(app)
            val session = SessionPlayer(player)
            var told: String? = null
            session.addListener(object : Player.Listener {
                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    told = mediaMetadata.artist?.toString()
                }
            })
            // A MediaSession reads the player when it is made; only later changes are told.
            assertNull(session.currentMediaItem)
            player.setMediaItem(MediaItem.Builder().setUri("file:///none.m4a")
                .setMediaMetadata(MediaMetadata.Builder().setTitle("Song").setArtist(tag).build()).build())
            idle()
            assertEquals(shown, session.mediaMetadata.artist?.toString())
            assertEquals(shown, told)
            assertEquals("Song", session.mediaMetadata.title?.toString())
            player.release()
        }
    }

    /** Android ends the app when a service started by a media button does not go to the foreground. */
    @Test fun aPlayButtonWithNothingToPlayStillGoesToTheForeground() {
        for (key in listOf(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)) {
            val controller = Robolectric.buildService(PlaybackService::class.java).create()
            val service = shadowOf(controller.get())
            // Called directly: the controller would also run what the command posts, and this must not wait for that.
            controller.get().onStartCommand(mediaButton(key), 0, 1)
            assertNotNull(service.lastForegroundNotification)
            assertFalse(service.isForegroundStopped)

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlaybackService.START_WAIT_MS + 1000))
            assertTrue(service.isForegroundStopped)
            assertTrue(service.notificationShouldRemoved)
            assertTrue(service.isStoppedBySelf)
            controller.destroy()
        }
    }

    @Test fun otherButtonsDoNotGoToTheForeground() {
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        controller.get().onStartCommand(mediaButton(KeyEvent.KEYCODE_MEDIA_STOP), 0, 1)
        assertNull(shadowOf(controller.get()).lastForegroundNotification)
        controller.destroy()
    }

    private fun mediaButton(key: Int) = Intent(Intent.ACTION_MEDIA_BUTTON)
        .setComponent(ComponentName(app, PlaybackService::class.java))
        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, key))
}
