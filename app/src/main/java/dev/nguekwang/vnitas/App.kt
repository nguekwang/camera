package dev.nguekwang.vnitas

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.data.work.MovedWorkers
import dev.nguekwang.vnitas.data.work.WorkScheduler
import dev.nguekwang.vnitas.image.Images
import dev.nguekwang.vnitas.playback.PlaybackService
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The app: the camera, the library (B2), the studio and the settings, behind one screen ([MainActivity]). */
@UnstableApi
class App : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    lateinit var container: AppContainer
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(MovedWorkers).build()

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        container = AppContainer(this)
        Snaps.purge(this)
        Screenshots.schedule(this)
        WorkScheduler.ensureChannel(this)
        placeDownloads()
        container.appScope.launch {
            WorkScheduler.schedulePeriodic(this@App)
            // The library is always the whole bucket now: a cache made for a folder would answer for the wrong files.
            if (container.settings.dropOldFolder()) {
                container.mediaCache.keys.toList().forEach { k -> runCatching { container.mediaCache.removeResource(k) } }
                container.resetConnection()
                WorkScheduler.syncNow(this@App)
            }
        }
        container.appScope.launch {
            container.settings.flow.map { it.mediaCacheMb }.distinctUntilChanged().collect {
                container.mediaCacheEvictor.setMaxBytes(it.toLong() * 1024 * 1024)
            }
        }
        container.appScope.launch { container.history.addVersion() }
        SelfUpdate.failed = { reason ->
            container.appScope.launch { container.history.add(HistoryEntry(AppHistory.APP, "update", ok = false, error = reason)) }
        }
        // Nothing of the update (the install, Android's questions) while music or a video plays or the screen is recorded.
        SelfUpdate.held = { dev.nguekwang.vnitas.playback.Playing.any || CaptureService.active != null }
        SelfUpdate.start(this)
    }

    /** Downloads belong in local://remote; brings others there and forgets deleted ones. */
    private fun placeDownloads() {
        container.appScope.launch {
            runCatching { dev.nguekwang.vnitas.data.local.DownloadPlace.sync(this@App, container) }
        }
    }

    /** Makes [tree] the local:// root and moves the downloads there. False when it is not a folder on this device. */
    fun chooseRoot(tree: Uri): Boolean = SaveFolder(this).set(tree).also { if (it) placeDownloads() }

    override fun newImageLoader(context: PlatformContext): ImageLoader = Images.newLoader(this, container)
}
