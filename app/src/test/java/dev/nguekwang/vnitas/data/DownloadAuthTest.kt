package dev.nguekwang.vnitas.data

import dev.nguekwang.vnitas.data.api.DownloadAuth
import dev.nguekwang.vnitas.data.api.DownloadGrant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class DownloadAuthTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After fun tearDown() = server.close()

    @Test fun reusesTokenUntilCloseToExpiry() = runTest {
        var now = 0L
        val fetches = AtomicInteger()
        val auth = DownloadAuth(fetch = { DownloadGrant("t${fetches.incrementAndGet()}", "https://f000.backblazeb2.com/file/b/", now + 3_600_000) }, now = { now })
        assertEquals("t1", auth.current().token)
        now = 3_600_000 - DownloadAuth.MARGIN_MS - 1
        assertEquals("t1", auth.current().token)
        now = 3_600_000 - DownloadAuth.MARGIN_MS + 1
        assertEquals("t2", auth.current().token)
    }

    @Test fun concurrentRefreshAfter401FetchesOnce() = runTest {
        val fetches = AtomicInteger()
        val auth = DownloadAuth(fetch = {
            delay(10)
            DownloadGrant("t${fetches.incrementAndGet()}", "https://f000.backblazeb2.com/file/b/", Long.MAX_VALUE)
        })
        assertEquals("t1", auth.current().token)
        (1..5).map { async { auth.current(forceRefresh = true, failedToken = "t1") } }.awaitAll()
        assertEquals(2, fetches.get())
    }

    @Test fun addsHeaderToB2HostOnlyAndRetriesOnceOn401() {
        val base = server.url("/file/bucket/").toString()
        val fetches = AtomicInteger()
        val auth = DownloadAuth(fetch = { DownloadGrant("tok${fetches.incrementAndGet()}", base, Long.MAX_VALUE) })
        kotlinx.coroutines.runBlocking { auth.current() }
        val client = OkHttpClient.Builder().addInterceptor(auth.interceptor).authenticator(auth.authenticator).build()

        server.enqueue(MockResponse.Builder().code(401).build())
        server.enqueue(MockResponse.Builder().code(200).body("ok").build())
        client.newCall(Request.Builder().url(auth.urlFor(base, "a/曲.mp3")).build()).execute().use { assertEquals(200, it.code) }
        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("tok1", first.headers["Authorization"])
        assertEquals("tok2", second.headers["Authorization"])
        assertEquals("/file/bucket/a/%E6%9B%B2.mp3", second.url.encodedPath)

        // Two 401s in a row: give up instead of looping.
        server.enqueue(MockResponse.Builder().code(401).build())
        server.enqueue(MockResponse.Builder().code(401).build())
        client.newCall(Request.Builder().url(base + "x").build()).execute().use { assertEquals(401, it.code) }
    }
}
