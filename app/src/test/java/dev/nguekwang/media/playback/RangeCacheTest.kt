package dev.nguekwang.media.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.test.core.app.ApplicationProvider
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * The player's data path (OkHttp + Media3 cache) against a server that
 * answers Range requests like B2: seeking asks only for the needed bytes,
 * and bytes already read come from the cache, not from the network again.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
// The plain Application, as when Promus was its own module: these tests need none of CameraApp.
@Config(sdk = [35], application = android.app.Application::class)
class RangeCacheTest {
    private val body = ByteArray(200_000) { (it % 251).toByte() }
    private lateinit var server: MockWebServer
    private lateinit var cacheDir: File
    private lateinit var cache: SimpleCache
    private val ranges = mutableListOf<String?>()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.headers["Range"]
                synchronized(ranges) { ranges += range }
                val m = range?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
                    ?: return MockResponse.Builder().code(200).body(Buffer().write(body)).build()
                val start = m.groupValues[1].toInt()
                val end = m.groupValues[2].toIntOrNull()?.coerceAtMost(body.size - 1) ?: (body.size - 1)
                return MockResponse.Builder().code(206)
                    .addHeader("Content-Range", "bytes $start-$end/${body.size}")
                    .body(Buffer().write(body, start, end - start + 1))
                    .build()
            }
        }
        server.start()
        cacheDir = Files.createTempDirectory("cache").toFile()
        cache = SimpleCache(cacheDir, AdjustableLruEvictor(50L shl 20), StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext()))
    }

    @After fun tearDown() {
        cache.release()
        cacheDir.deleteRecursively()
        server.close()
    }

    private fun read(position: Long, length: Int): ByteArray {
        val source = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(OkHttpClient()))
            .createDataSource()
        val spec = DataSpec.Builder().setUri(Uri.parse(server.url("/file/b/song.flac").toString()))
            .setPosition(position).setLength(length.toLong()).setKey("b2:id:song.flac").build()
        source.open(spec)
        val out = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = source.read(out, off, length - off)
            if (n < 0) break
            off += n
        }
        source.close()
        return out
    }

    @Test fun seekUsesRangeAndCacheAvoidsRefetch() {
        val a = read(150_000, 4_000)
        assertArrayEquals(body.copyOfRange(150_000, 154_000), a)
        assertEquals(listOf("bytes=150000-153999"), ranges.toList())

        // Same part again (seek back): served from the cache, no request.
        read(150_000, 4_000)
        assertEquals(1, ranges.size)

        // A different position: only that range is requested, never from 0.
        val b = read(10_000, 2_000)
        assertArrayEquals(body.copyOfRange(10_000, 12_000), b)
        assertEquals("bytes=10000-11999", ranges.last())
        assertTrue(ranges.none { it == null || it.startsWith("bytes=0-") })
    }

    @Test fun evictorKeepsCacheUnderLimitAfterShrinking() {
        read(0, 100_000)
        val ev = AdjustableLruEvictor(50L shl 20)
        assertTrue(cache.cacheSpace >= 100_000)
        cache.release()
        val small = SimpleCache(cacheDir, ev, StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext()))
        ev.setMaxBytes(10_000)
        assertTrue("cache trimmed to ${small.cacheSpace}", small.cacheSpace <= 10_000)
        cache = small
    }
}
