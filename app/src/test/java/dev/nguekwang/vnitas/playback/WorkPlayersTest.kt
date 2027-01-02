package dev.nguekwang.vnitas.playback

import android.app.Application
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.ui.video.AppPlayer
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The studio's songs and movies play on when their editor closes, and only then. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class WorkPlayersTest {
    private class Work(app: Application) : WorkPlayer {
        override val player: ExoPlayer = AppPlayer.build(app)
        var released = false
            private set

        fun play() {
            player.setMediaSource(SilenceMediaSource(60_000_000))
            player.prepare()
            player.play()
        }

        override fun release() {
            released = true
            player.release()
        }
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val works = WorkPlayers(app) {}

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun enter(key: String) = works.open(key) { Work(app) }.also { works.enter(key) }

    @After fun close() = works.closeAll()

    @Test fun whatPlaysGoesOnAndIsFoundAgain() {
        val a = enter("a")
        a.play()
        works.leave("a")
        idle()
        assertFalse(a.released)
        assertTrue(Playing.any)
        assertSame(a, enter("a"))
    }

    @Test fun whatDoesNotPlayIsReleased() {
        val a = enter("a")
        works.leave("a")
        assertTrue(a.released)
        assertNotSame(a, enter("a"))
    }

    @Test fun pausedFromTheNotificationItStaysAndStoppedItIsReleased() {
        val a = enter("a")
        a.play()
        works.leave("a")
        a.player.pause()
        idle()
        assertFalse(a.released)
        a.player.stop()
        idle()
        assertTrue(a.released)
    }

    @Test fun anotherWorkTakesOver() {
        val a = enter("a")
        a.play()
        works.leave("a")
        val b = enter("b")
        idle()
        assertFalse(a.released)
        b.play()
        idle()
        assertTrue(a.released)
        assertFalse(b.released)
    }

    /** Reopened while the first editor still slides out: that one closes last. */
    @Test fun theOldEditorClosingDoesNotTakeThePlayerFromTheNewOne() {
        val a = enter("a")
        enter("a")
        works.leave("a")
        assertFalse(a.released)
        works.leave("a")
        assertTrue(a.released)
    }

    @Test fun theAppsScreenClosingEndsIt() {
        val a = enter("a")
        a.play()
        works.closeAll()
        works.leave("a")
        assertTrue(a.released)
        assertFalse(Playing.any)
    }
}
