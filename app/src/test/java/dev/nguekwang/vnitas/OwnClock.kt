package dev.nguekwang.vnitas

import android.os.SystemClock
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * A Compose clock for one test. Compose's shared one stops after the first test of the run that
 * draws with it, and later changes would then never reach the screen.
 */
class OwnClock {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Main + clock)
    val recomposer = Recomposer(scope.coroutineContext)

    init { scope.launch { recomposer.runRecomposeAndApplyChanges() } }

    fun frame() = clock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)

    fun stop() = scope.cancel()
}
