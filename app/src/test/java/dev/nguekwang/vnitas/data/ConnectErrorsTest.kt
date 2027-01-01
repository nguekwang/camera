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

    private val newKey = "Create a B2 key limited to the bucket media, with read access"
    private fun b2Problem(code: String) = "B2 had a problem. Retry later ($code)"

    @Test fun b2SignIn() = runTest {
        // B2 answers "unauthorized" to a wrong keyID or applicationKey: the key, not the network.
        for (code in listOf("unauthorized", "bad_auth_token")) {
            signIn = 401 to """{"status":401,"code":"$code","message":""}"""
            assertEquals("The B2 key is not valid. Check it in temperatio", b2())
        }
        for (status in listOf(429, 500, 503)) {
            signIn = status to """{"code":"code$status"}"""
            assertEquals(b2Problem("code$status"), b2())
        }
    }

    /** Every key the app refuses ends in one thing to do, except a wrong bucket name. */
    @Test fun b2KeyChecks() = runTest {
        for (refused in listOf(
            200 to """{"accountId":"acct","apiInfo":{}}""",
            key(account = "key1"),
            key(caps = """$read,"writeKeys""""),
            key(buckets = "null"),
            key(prefix = """"media""""),
            key(caps = """"listFiles""""),
        )) {
            signIn = refused
            assertEquals(newKey, b2())
        }
        signIn = key(buckets = """[{"id":"b2","name":"other"}]""")
        assertEquals("The B2 key is for another bucket, not media", b2())
        signIn = key(buckets = """[{"name":"media"}]""")
        assertEquals(b2Problem("no bucket ID"), b2())
        signIn = key()
        assertEquals(b2Problem("not https"), b2(https = true))
        signIn = key(token = "")
        assertEquals(b2Problem("no sign-in token"), b2())
    }

    @Test fun b2DownloadToken() = runTest {
        for ((answer, text) in listOf(
            (404 to """{"code":"not_found"}""") to b2Problem("not_found"),
            (401 to """{"code":"unauthorized"}""") to newKey,
            (403 to """{"code":"access_denied"}""") to "The B2 key is not valid. Check it in temperatio",
            (503 to """{"code":"service_unavailable"}""") to b2Problem("service_unavailable"),
            (400 to """{"code":"bad_request"}""") to b2Problem("bad_request"),
            (200 to "{}") to b2Problem("no download token"),
        )) {
            download = answer
            assertEquals(text, b2())
        }
    }

    @Test fun gitHubAnswers() = runTest {
        assertEquals("Enter the GitHub token in temperatio", gitHub(token = null))
        // A character no token has is a wrong token too.
        assertEquals("The GitHub token is not valid. Check it in temperatio", gitHub(token = "\u3042"))
        for ((answer, text) in listOf(
            (401 to "Bad credentials") to "The GitHub token is not valid. Check it in temperatio",
            (403 to "why") to "The GitHub token lacks a permission (why)",
            (403 to "API rate limit exceeded") to "GitHub had a problem. Retry later (403)",
            (500 to "why") to "GitHub had a problem. Retry later (500)",
        )) {
            user = answer.first to """{"message":"${answer.second}"}"""
            assertEquals(text, gitHub())
        }
    }

    @Test fun brokenConnections() = runTest {
        for (e in listOf(UnknownHostException("h"), ConnectException("refused"), SocketTimeoutException("timeout"), SSLHandshakeException("bad"), IOException("reset"))) {
            assertEquals("Cannot connect to B2. Check the network", b2(e))
            assertEquals("Cannot connect to GitHub. Check the network", gitHub(e))
        }
    }

    @Test fun anythingElse() = runTest {
        user = 200 to "{}"
        assertEquals("Unexpected error (NullPointerException)", gitHub())
    }
}
