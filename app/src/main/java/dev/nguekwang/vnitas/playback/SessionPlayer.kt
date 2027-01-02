package dev.nguekwang.vnitas.playback

import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The [player] as its session shows it (notification, lock screen, Bluetooth, the app's own music
 * controls). The artist is always a text: empty when the file has none, or has the word "null"
 * that some tools write in its tag. Without it the phone's media controls can show "null".
 */
@UnstableApi
class SessionPlayer(player: Player) : ForwardingSimpleBasePlayer(player) {
    override fun getState(): State {
        val state = super.getState()
        if (state.timeline.isEmpty) return state
        val shown = player.mediaMetadata
        val artist = shown.artist?.takeUnless { it.isBlank() || it.trim().toString().equals("null", ignoreCase = true) } ?: ""
        return state.buildUpon()
            .setPlaylist(state.timeline, state.currentTracks, shown.buildUpon().setArtist(artist).build())
            .build()
    }
}
