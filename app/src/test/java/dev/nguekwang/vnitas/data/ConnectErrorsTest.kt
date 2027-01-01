package dev.nguekwang.vnitas.data

import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.data.api.B2Credentials
import dev.nguekwang.vnitas.data.api.B2Direct
import dev.nguekwang.vnitas.data.api.GitHub
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/** Every reason the two connect buttons of temperatio can show, each brought about for real and read as the screen shows it. */
class ConnectErrorsTest {
    private val server = MockWebServer()
    private var signIn = 200 to ""
    private var download = 200 to """{"authorizationToken":"dl"}"""
    private var user = 200 to """{"login":"me"}"""
    private val base get() = server.url("").toString().trimEnd('/')

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val (code, body) = when (request.url.encodedPath.substringAfterLast('/')) {
                    "b2_authorize_account" -> signIn
                    "b2_get_download_authorization" -> download
                    else -> user
                }
                return MockResponse.Builder().code(code).body(body).build()
            }
        }
        server.start()
        signIn = key()
    }

    @After fun tearDown() = server.close()

    private val read = """"listFiles","readFiles","shareFiles""""

    private fun key(
        account: String = "acct", caps: String = read, prefix: String = "null",
        buckets: String = """[{"id":"b1","name":"media"}]""", token: String = """"authorizationToken":"t",""",
    ) = 200 to """{"accountId":"$account",$token"apiInfo":{"storageApi":{"apiUrl":"$base","downloadUrl":"$base",
        "allowed":{"buckets":$buckets,"capabilities":[$caps],"namePrefix":$prefix}}}}"""

    private fun failing(e: IOException?) =
        OkHttpClient.Builder().apply { if (e != null) addInterceptor(Interceptor { throw e }) }.build()

    private suspend fun shown(block: suspend () -> Unit): String {
        try {
            block()
        } catch (e: Exception) {
            return ErrorText.of(e)
        }
        fail("expected a failure")
        return ""
    }

    private suspend fun b2(e: IOException? = null, https: Boolean = false) = shown {
        B2Direct(failing(e), { B2Credentials("key1", "secret", "media") }, base, pause = {}, requireHttps = https).info()
    }

    private suspend fun gitHub(e: IOException? = null, token: String? = "t0k") = shown { GitHub(failing(e), { token }, base).login() }

    @Test fun b2SignIn() = runTest {
        // B2 answers "unauthorized" to a wrong keyID or applicationKey: the key, not the network.
        for (code in listOf("unauthorized", "bad_auth_token")) {
            signIn = 401 to """{"status":401,"code":"$code","message":""}"""
            assertEquals("The B2 key is invalid or was deleted", b2())
        }
        for (status in listOf(429, 503)) {
            signIn = status to """{"code":"busy"}"""
            assertEquals("Could not connect to B2: B2 is busy. Retry later", b2())
        }
        signIn = 500 to """{"code":"internal_error"}"""
        assertEquals("Could not connect to B2: B2 request failed: internal_error", b2())
    }

    @Test fun b2KeyChecks() = runTest {
        signIn = 200 to """{"accountId":"acct","apiInfo":{}}"""
        assertEquals("The key has no access to B2 storage. Create a key limited to the bucket media", b2())
        signIn = key(account = "key1")
        assertEquals("This is the account's master key. Create an application key limited to the bucket", b2())
        signIn = key(caps = """$read,"writeKeys"""")
        assertEquals("The key can manage keys or delete buckets (writeKeys). Create a key limited to the bucket", b2())
        signIn = key(buckets = "null")
        assertEquals("The key is not limited to a bucket. Create a key limited to media", b2())
        signIn = key(buckets = """[{"id":"b2","name":"other"}]""")
        assertEquals("The key is limited to another bucket, not media", b2())
        signIn = key(buckets = """[{"name":"media"}]""")
        assertEquals("B2 did not give the bucket's ID", b2())
        signIn = key(prefix = """"media"""")
        assertEquals("The key's folder limit must end with /", b2())
        signIn = key(caps = """"listFiles"""")
        assertEquals("The key needs listFiles, readFiles, shareFiles", b2())
        signIn = key()
        assertEquals("B2 answered with a non-https address", b2(https = true))
        signIn = key(token = "")
        assertEquals("B2 did not give a sign-in token", b2())
    }

    @Test fun b2DownloadToken() = runTest {
        for ((answer, text) in listOf(
            (404 to """{"code":"not_found"}""") to "File not found. It may have been deleted",
            (401 to """{"code":"unauthorized"}""") to "The B2 key lacks a permission for this",
            (403 to """{"code":"access_denied"}""") to "The B2 key is invalid or was deleted",
            (503 to """{"code":"service_unavailable"}""") to "Could not connect to B2: B2 is busy. Retry later",
            (400 to """{"code":"bad_request"}""") to "Could not connect to B2: B2 request failed: bad_request",
            (200 to "{}") to "Could not connect to B2: B2 gave no download token",
        )) {
            download = answer
            assertEquals(text, b2())
        }
    }

    @Test fun gitHubAnswers() = runTest {
        assertEquals("Enter a GitHub token in temperatio", gitHub(token = null))
        assertEquals("Unexpected char 0x3042 at 7 in Authorization value", gitHub(token = "\u3042"))
        for ((status, text) in listOf(
            401 to "The GitHub token is not valid. Check it in temperatio",
            403 to "The GitHub token may not do this (why)",
            500 to "GitHub error (500): why",
        )) {
            user = status to """{"message":"why"}"""
            assertEquals(text, gitHub())
        }
    }

    /** The same five for both, each naming the service that was called. */
    @Test fun brokenConnections() = runTest {
        for ((name, call) in listOf<Pair<String, suspend (IOException) -> String>>("B2" to { b2(it) }, "GitHub" to { gitHub(it) })) {
            assertEquals("$name not found. Check the network", call(UnknownHostException("h")))
            assertEquals("Cannot connect to $name", call(ConnectException("refused")))
            assertEquals("The connection timed out", call(SocketTimeoutException("timeout")))
            assertEquals("Could not establish a secure (HTTPS) connection", call(SSLHandshakeException("bad")))
            assertEquals("Network error: reset", call(IOException("reset")))
        }
    }

    @Test fun anythingElseIsShownAsItIs() = runTest {
        user = 200 to "{}"
        assertEquals("NullPointerException", gitHub())
    }
}
