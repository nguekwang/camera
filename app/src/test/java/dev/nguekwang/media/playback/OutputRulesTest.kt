package dev.nguekwang.media.playback

import android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
import android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
import android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
import android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
import android.media.AudioDeviceInfo.TYPE_USB_HEADSET
import android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
import android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The table of section 5-4, checked against the pure rules. */
class OutputRulesTest {
    private val BLE_HEADSET = 26

    @Test fun android13RoutedDevices() {
        assertEquals(OutputRoute.BLUETOOTH, OutputClassifier.fromRouted(listOf(TYPE_BLUETOOTH_A2DP)))
        assertEquals(OutputRoute.BLUETOOTH, OutputClassifier.fromRouted(listOf(BLE_HEADSET)))
        assertEquals(OutputRoute.BLUETOOTH, OutputClassifier.fromRouted(listOf(TYPE_BLUETOOTH_SCO)))
        assertEquals(OutputRoute.SPEAKER, OutputClassifier.fromRouted(listOf(TYPE_BUILTIN_SPEAKER)))
        assertEquals(OutputRoute.WIRED, OutputClassifier.fromRouted(listOf(TYPE_WIRED_HEADPHONES)))
        assertEquals(OutputRoute.WIRED, OutputClassifier.fromRouted(listOf(TYPE_USB_HEADSET)))
        // Bluetooth plus speaker at once (e.g. duplicated output): not safe.
        assertEquals(OutputRoute.UNKNOWN, OutputClassifier.fromRouted(listOf(TYPE_BLUETOOTH_A2DP, TYPE_BUILTIN_SPEAKER)))
        assertEquals(OutputRoute.UNKNOWN, OutputClassifier.fromRouted(emptyList()))
    }

    @Test fun olderAndroidConnectedDevices() {
        val speaker = listOf(TYPE_BUILTIN_SPEAKER, TYPE_BUILTIN_EARPIECE)
        // Paired but not connected never shows up in the list: speaker only.
        assertEquals(OutputRoute.SPEAKER, OutputClassifier.fromConnected(speaker, a2dpOn = false, speakerphoneOn = false))
        assertEquals(OutputRoute.BLUETOOTH, OutputClassifier.fromConnected(speaker + TYPE_BLUETOOTH_A2DP, a2dpOn = true, speakerphoneOn = false))
        // Connected but media not routed to A2DP: not Bluetooth.
        assertEquals(OutputRoute.UNKNOWN, OutputClassifier.fromConnected(speaker + TYPE_BLUETOOTH_A2DP, a2dpOn = false, speakerphoneOn = false))
        // Speaker forced on while Bluetooth is connected.
        assertEquals(OutputRoute.SPEAKER, OutputClassifier.fromConnected(speaker + TYPE_BLUETOOTH_A2DP, a2dpOn = true, speakerphoneOn = true))
        // Wired and Bluetooth together: cannot tell which one plays, safe side.
        assertEquals(OutputRoute.UNKNOWN, OutputClassifier.fromConnected(speaker + TYPE_BLUETOOTH_A2DP + TYPE_WIRED_HEADSET, a2dpOn = true, speakerphoneOn = false))
        assertEquals(OutputRoute.WIRED, OutputClassifier.fromConnected(speaker + TYPE_WIRED_HEADSET, a2dpOn = false, speakerphoneOn = false))
        // LE Audio on Android 12.
        assertEquals(OutputRoute.BLUETOOTH, OutputClassifier.fromConnected(speaker + BLE_HEADSET, a2dpOn = false, speakerphoneOn = false))
        // SCO alone (a call headset link) is not media output on old versions.
        assertEquals(OutputRoute.SPEAKER, OutputClassifier.fromConnected(speaker + TYPE_BLUETOOTH_SCO, a2dpOn = false, speakerphoneOn = false))
    }

    @Test fun startRules() {
        assertTrue(PlaybackRules.canStart(OutputRoute.BLUETOOTH, bluetoothRequired = true))
        OutputRoute.entries.filter { it != OutputRoute.BLUETOOTH }.forEach {
            assertFalse("$it must not start", PlaybackRules.canStart(it, bluetoothRequired = true))
            assertTrue(PlaybackRules.canStart(it, bluetoothRequired = false))
        }
    }

    @Test fun pauseRules() {
        // Bluetooth removed / disconnected / switched to speaker / switched to wired: pause.
        listOf(OutputRoute.SPEAKER, OutputRoute.WIRED, OutputRoute.OTHER, OutputRoute.UNKNOWN).forEach {
            assertTrue(PlaybackRules.mustPause(it, bluetoothRequired = true, playWhenReady = true))
        }
        // Still on Bluetooth (screen off, background): keep playing.
        assertFalse(PlaybackRules.mustPause(OutputRoute.BLUETOOTH, bluetoothRequired = true, playWhenReady = true))
        // Already paused: nothing to do (and reconnecting never sets playWhenReady).
        assertFalse(PlaybackRules.mustPause(OutputRoute.SPEAKER, bluetoothRequired = true, playWhenReady = false))
    }
}
