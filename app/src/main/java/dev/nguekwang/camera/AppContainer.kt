package dev.nguekwang.camera

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dev.nguekwang.camera.data.LibraryRepository
import dev.nguekwang.camera.data.api.B2Credentials
import dev.nguekwang.camera.data.api.B2Direct
import dev.nguekwang.camera.data.api.ApiService
import dev.nguekwang.camera.core.NotConfiguredException
import dev.nguekwang.camera.data.api.DownloadAuth
import dev.nguekwang.camera.data.api.DownloadGrant
import dev.nguekwang.camera.data.db.AppDatabase
import dev.nguekwang.camera.data.settings.SecretStore
import dev.nguekwang.camera.data.settings.SettingsRepository
import dev.nguekwang.camera.playback.AdjustableLruEvictor
import dev.nguekwang.camera.playback.PlaybackNotices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Hand-made dependency container, one per process. */
@UnstableApi
class AppContainer(private val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(context)
    val secrets = SecretStore(context)
    /** The GitHub token, for documents. */
    val ghToken = dev.nguekwang.camera.data.settings.GitHubTokenStore(context)
    val db: AppDatabase = AppDatabase.create(context)
    val notices = PlaybackNotices()
    /** Screen lock: fingerprint or face every time the app comes to the front. */
    val lock = dev.nguekwang.camera.ui.lock.AppLock()
    private val runtimePrefs = context.getSharedPreferences("runtime", Context.MODE_PRIVATE)

    /** Base client for everything; no auth here. */
    val baseHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** The B2 client: the key from [secrets], the bucket and folder from Settings. */
    @Volatile private var bucketCache: Pair<String, String> = runBlocking { settings.current().let { it.bucket to it.prefix } }

    private val b2 = B2Direct(baseHttp, credentials = {
        val s = secrets.get() ?: throw NotConfiguredException()
        val (bucket, prefix) = bucketCache
        B2Credentials(s.keyId, s.appKey, bucket, prefix)
    })

    suspend fun api(): ApiService {
        if (secrets.get() == null || bucketCache.first.isBlank()) throw NotConfiguredException()
        return b2
    }

    /** Forget the B2 sign-in and download token (after settings change). */
    suspend fun resetConnection() {
        bucketCache = settings.current().let { it.bucket to it.prefix }
        b2.reset()
        downloadAuth.clear()
        runtimePrefs.edit().remove("base_url").apply()
    }

    val downloadAuth = DownloadAuth(
        fetch = {
            val t = api().downloadToken()
            DownloadGrant(t.token, t.baseUrl, t.expiresAt)
        },
        onNewBaseUrl = { runtimePrefs.edit().putString("base_url", it).apply() },
    )

    /** Base URL of the bucket for building media URLs, without a network call when known. */
    suspend fun mediaBaseUrl(): String =
        downloadAuth.cachedBaseUrl() ?: runtimePrefs.getString("base_url", null) ?: downloadAuth.current().baseUrl

    fun mediaBaseUrlBlocking(): String = runBlocking { mediaBaseUrl() }

    /** Client for B2 downloads: adds the short-lived token and renews it on 401. */
    val mediaHttp: OkHttpClient = baseHttp.newBuilder()
        .addInterceptor(downloadAuth.interceptor)
        .authenticator(downloadAuth.authenticator)
        .build()

    val mediaCacheEvictor = AdjustableLruEvictor(
        runBlocking { settings.current().mediaCacheMb.toLong() } * 1024 * 1024
    )

    val mediaCache: SimpleCache by lazy {
        SimpleCache(File(context.cacheDir, "media"), mediaCacheEvictor, StandaloneDatabaseProvider(context))
    }

    /**
     * Data sources for the players: local files directly; B2 over OkHttp
     * (Range requests) through the on-disk cache, keyed by file path.
     */
    val mediaDataSourceFactory: DefaultDataSource.Factory by lazy {
        val http = OkHttpDataSource.Factory(mediaHttp).setUserAgent("fons/${BuildConfig.VERSION_NAME}")
        val cached = CacheDataSource.Factory()
            .setCache(mediaCache)
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        DefaultDataSource.Factory(context, cached)
    }

    val repository = LibraryRepository(context, this)

    /** GitHub for documents: Markdown and program sources. Pictures, movies and sound stay on B2. */
    val github = dev.nguekwang.camera.data.api.GitHub(baseHttp, token = { ghToken.get() })

    val artDir: File get() = File(context.filesDir, "art").apply { mkdirs() }
    val videoThumbDir: File get() = File(context.cacheDir, "vthumb").apply { mkdirs() }
    val downloadDir: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply { mkdirs() }
}
