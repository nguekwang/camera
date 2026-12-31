package dev.nguekwang.camera

import android.app.Application
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.nguekwang.camera.data.work.MovedWorkers
import dev.nguekwang.camera.data.work.WorkScheduler
import dev.nguekwang.camera.image.Images
import dev.nguekwang.camera.playback.PlaybackService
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
        container = AppContainer(this)
        Snaps.purge(this)
        Screenshots.schedule(this)
        WorkScheduler.ensureChannel(this)
        // When no screen of the app is visible, the lock starts counting; coming back asks for
        // the fingerprint or face again (AppLock.GRACE_MS).
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) container.lock.left()
            if (e == Lifecycle.Event.ON_START) container.lock.returned()
        })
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
        // Install updates only while nothing plays in the background.
        SelfUpdate.mayInstall = { !PlaybackService.running }
        SelfUpdate.start(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = Images.newLoader(this, container)
}
