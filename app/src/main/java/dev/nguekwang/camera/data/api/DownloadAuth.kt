package dev.nguekwang.camera.data.api

import dev.nguekwang.camera.core.MediaTypes
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

data class DownloadGrant(val token: String, val baseUrl: String, val expiresAt: Long)

/**
 * Holds the short-lived B2 download token issued by the API server and
 * renews it before it runs out (or right away after a 401 from B2).
 * The token travels only in the Authorization header, never in URLs, so
 * cache keys and logs do not contain it.
 */
class DownloadAuth(
    private val fetch: suspend () -> DownloadGrant,
    private val now: () -> Long = System::currentTimeMillis,
    private val onNewBaseUrl: (String) -> Unit = {},
) {
    private val mutex = Mutex()
    @Volatile private var grant: DownloadGrant? = null

    suspend fun current(forceRefresh: Boolean = false, failedToken: String? = null): DownloadGrant = mutex.withLock {
        val g = grant
        // Another request may have already refreshed after the same 401.
        if (g != null && failedToken != null && g.token != failedToken && g.expiresAt - now() > MARGIN_MS) return g
        if (!forceRefresh && g != null && g.expiresAt - now() > MARGIN_MS) return g
        val fresh = fetch()
        grant = fresh
        onNewBaseUrl(fresh.baseUrl)
        fresh
    }

    fun clear() {
        grant = null
    }

    /** Last known base URL, for building playable URLs without a network call. */
    fun cachedBaseUrl(): String? = grant?.baseUrl

    fun urlFor(baseUrl: String, path: String): String = baseUrl.trimEnd('/') + "/" + MediaTypes.encodePath(path)

    fun isDownloadHost(host: String): Boolean {
        val b = grant?.baseUrl?.toHttpUrlOrNull() ?: return false
        return b.host == host
    }

    /** OkHttp interceptor: adds the B2 token to requests going to the B2 download host. */
    val interceptor = Interceptor { chain ->
        val req = chain.request()
        if (req.header("Authorization") != null || !looksLikeB2(req)) return@Interceptor chain.proceed(req)
        val g = runBlocking { current() }
        chain.proceed(req.newBuilder().header("Authorization", g.token).build())
    }

    /** OkHttp authenticator: on 401 from B2, get a new token once and retry. */
    val authenticator = Authenticator { _: Route?, response: Response ->
        val req = response.request
        if (!looksLikeB2(req) || response.priorResponse != null) return@Authenticator null
        val used = req.header("Authorization")
        val g = runCatching { runBlocking { current(forceRefresh = true, failedToken = used) } }.getOrNull()
            ?: return@Authenticator null
        req.newBuilder().header("Authorization", g.token).build()
    }

    private fun looksLikeB2(req: Request): Boolean {
        if (isDownloadHost(req.url.host)) return true
        // Before the first grant: B2 download hosts are fNNN.backblazeb2.com.
        return req.url.host.endsWith(".backblazeb2.com") && req.url.encodedPath.startsWith("/file/")
    }

    companion object {
        const val MARGIN_MS = 5 * 60 * 1000L
    }
}
