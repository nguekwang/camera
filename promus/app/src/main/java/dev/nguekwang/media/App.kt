package dev.nguekwang.media

import android.app.Application
import android.content.Context
import dev.nguekwang.media.core.Fixed
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.nguekwang.media.data.work.WorkScheduler
import dev.nguekwang.media.image.Images
import dev.nguekwang.media.playback.PlaybackService
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@UnstableApi
class App : Application(), SingletonImageLoader.Factory {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        WorkScheduler.ensureChannel(this)
        // Lock the screens whenever none of them is visible; the next return asks for the fingerprint or face.
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) container.lock.lock()
        })
        // Install updates only while nothing plays in the background.
        SelfUpdate.mayInstall = { !PlaybackService.running }
        if (!BuildConfig.DEBUG) SelfUpdate.start(this)
        container.appScope.launch {
            container.settings.flow
                .map { it.autoSync to it.syncIntervalHours }
                .distinctUntilChanged()
                .collect { (auto, hours) -> WorkScheduler.schedulePeriodic(this@App, auto, hours) }
        }
        container.appScope.launch {
            container.settings.flow.map { it.mediaCacheMb }.distinctUntilChanged().collect {
                container.mediaCacheEvictor.setMaxBytes(it.toLong() * 1024 * 1024)
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = Images.newLoader(this, container)
}
