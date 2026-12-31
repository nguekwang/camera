package dev.nguekwang.media.playback

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/** The rules of "Bluetooth only" playback, without Android objects. */
object PlaybackRules {
    /** May a new play request start playback? */
    fun canStart(route: OutputRoute, bluetoothRequired: Boolean): Boolean =
        !bluetoothRequired || route == OutputRoute.BLUETOOTH

    /** Must running (or about-to-resume) playback be paused now? */
    fun mustPause(route: OutputRoute, bluetoothRequired: Boolean, playWhenReady: Boolean): Boolean =
        playWhenReady && bluetoothRequired && route != OutputRoute.BLUETOOTH

    const val BLOCKED_MESSAGE = "Cannot play: no Bluetooth earphones connected"
    const val PAUSED_MESSAGE = "Paused: Bluetooth output disconnected"
}

/**
 * Wraps the real player so every play request, whatever sends it (app
 * screens, notification, lock screen, Bluetooth buttons, Android Auto), goes
 * through the Bluetooth check. Pausing is never blocked.
 */
@UnstableApi
class BluetoothGatePlayer(
    player: Player,
    private val allowStart: () -> Boolean,
    private val onBlocked: () -> Unit,
) : ForwardingPlayer(player) {
    override fun play() {
        if (allowStart()) super.play() else onBlocked()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (!playWhenReady || allowStart()) super.setPlayWhenReady(playWhenReady) else onBlocked()
    }
}
