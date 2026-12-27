package dev.nguekwang.media

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dev.nguekwang.media.data.LibraryRepository
import dev.nguekwang.media.data.api.ApiFactory
import dev.nguekwang.media.data.api.ApiService
import dev.nguekwang.media.data.api.DownloadAuth
import dev.nguekwang.media.data.api.DownloadGrant
import dev.nguekwang.media.data.db.AppDatabase
import dev.nguekwang.media.data.settings.SecretStore
import dev.nguekwang.media.data.settings.SettingsRepository
import dev.nguekwang.media.playback.AdjustableLruEvictor
import dev.nguekwang.media.playback.PlaybackNotices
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
    val db: AppDatabase = AppDatabase.create(context)
    val notices = PlaybackNotices()
    private val runtimePrefs = context.getSharedPreferences("runtime", Context.MODE_PRIVATE)

    /** Base client for everything; no auth here. */
    val baseHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile private var apiCache: Pair<String, ApiService>? = null

    suspend fun api(): ApiService {
        val url = settings.current().apiBaseUrl
        apiCache?.let { if (it.first == url) return it.second }
        val created = ApiFactory.create(url, baseHttp) { secrets.getToken() }
        apiCache = url to created
        return created
    }

    /** Forget the cached API client and download token (after settings change). */
    fun resetConnection() {
        apiCache = null
        downloadAuth.clear()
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
        val http = OkHttpDataSource.Factory(mediaHttp).setUserAgent("B2Media/${BuildConfig.VERSION_NAME}")
        val cached = CacheDataSource.Factory()
            .setCache(mediaCache)
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        DefaultDataSource.Factory(context, cached)
    }

    val repository = LibraryRepository(context, this)

    val artDir: File get() = File(context.filesDir, "art").apply { mkdirs() }
    val videoThumbDir: File get() = File(context.cacheDir, "vthumb").apply { mkdirs() }
    val downloadDir: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply { mkdirs() }
}
