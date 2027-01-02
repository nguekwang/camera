package dev.nguekwang.vnitas.ui.video

import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The video's player outlives its screen (owner, 2027-01-02): opening the same video again finds
 * the same player, and only [VideoDock.close] releases it. A video that never loaded is not docked.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class VideoDockTest {
    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }

    @Test fun thePlayerStaysUntilClosed() {
        val dock = ApplicationProvider.getApplicationContext<App>().container.video
        dock.open("missing/clip.mp4")
        val player = dock.player
        assertNotNull(player)
        dock.open("missing/clip.mp4")
        assertSame(player, dock.player)
        settle()
        assertNotNull("the missing file is told", dock.error)

        dock.lower()
        assertNull("nothing loaded, nothing docked", dock.player)
        assertEquals(false, dock.docked.value)
        assertNull(dock.now.value)
        dock.close()
    }
}
