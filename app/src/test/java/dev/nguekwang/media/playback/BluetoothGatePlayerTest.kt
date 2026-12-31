package dev.nguekwang.media.playback

import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@UnstableApi
private class FakePlayer : SimpleBasePlayer(Looper.getMainLooper()) {
    var wantsPlay = false
    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlayWhenReady(wantsPlay, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .build()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        wantsPlay = playWhenReady
        return Futures.immediateVoidFuture()
    }
}

/** Every play request that reaches the session player goes through the gate. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
// The plain Application, as when Promus was its own module: these tests need none of CameraApp.
@Config(sdk = [35], application = android.app.Application::class)
class BluetoothGatePlayerTest {
    private var route = OutputRoute.SPEAKER
    private var required = true
    private var blocked = 0
    private val fake = FakePlayer()
    private val gate = BluetoothGatePlayer(fake, { PlaybackRules.canStart(route, required) }, { blocked++ })

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun playIsRefusedWithoutBluetooth() {
        gate.play()
        gate.playWhenReady = true
        idle()
        assertFalse(fake.wantsPlay)
        assertEquals(2, blocked)
    }

    @Test fun playIsAllowedOnBluetoothAndPauseAlwaysWorks() {
        route = OutputRoute.BLUETOOTH
        gate.play()
        idle()
        assertTrue(fake.wantsPlay)
        route = OutputRoute.SPEAKER
        gate.pause()
        idle()
        assertFalse(fake.wantsPlay)
        assertEquals(0, blocked)
    }

    @Test fun wiredAndUnknownAreRefused() {
        for (r in listOf(OutputRoute.WIRED, OutputRoute.UNKNOWN, OutputRoute.OTHER)) {
            route = r
            gate.play()
        }
        idle()
        assertFalse(fake.wantsPlay)
        assertEquals(3, blocked)
    }

    @Test fun switchOffOnlyWhenUserTurnsModeOff() {
        required = false
        gate.play()
        idle()
        assertTrue(fake.wantsPlay)
    }
}
