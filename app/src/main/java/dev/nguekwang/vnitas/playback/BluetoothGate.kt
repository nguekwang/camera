package dev.nguekwang.vnitas.playback

/**
 * When Bluetooth goes away, playback pauses. Pressing play again plays through whatever output
 * is there now (owner, 2026-12-31: no Bluetooth-only mode and no setting for it).
 */
object PlaybackRules {
    /** Must running (or about-to-resume) playback be paused now that the output went from [previous] to [route]? */
    fun mustPause(previous: OutputRoute?, route: OutputRoute, playWhenReady: Boolean): Boolean =
        playWhenReady && previous == OutputRoute.BLUETOOTH && route != OutputRoute.BLUETOOTH

    const val PAUSED_MESSAGE = "Paused: Bluetooth output disconnected"
}
