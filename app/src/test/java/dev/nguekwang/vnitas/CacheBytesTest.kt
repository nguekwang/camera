package dev.nguekwang.vnitas

import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The cache size in the settings tab counts playback, images and video thumbnails together. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class CacheBytesTest {
    @Test fun countsEveryCache() {
        val c = ApplicationProvider.getApplicationContext<App>().container
        val before = c.cacheBytes()
        File(c.imageCacheDir.apply { mkdirs() }, "image").writeBytes(ByteArray(100))
        File(c.videoThumbDir, "thumb").writeBytes(ByteArray(20))
        val hole = c.mediaCache.startReadWrite("video", 0, 3)
        val playback = c.mediaCache.startFile("video", 0, 3)
        playback.writeBytes(ByteArray(3))
        c.mediaCache.commitFile(playback, 3)
        c.mediaCache.releaseHoleSpan(hole)
        assertEquals(before + 123, c.cacheBytes())
    }
}
