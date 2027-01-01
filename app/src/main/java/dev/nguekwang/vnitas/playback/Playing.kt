package dev.nguekwang.vnitas.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.SelfUpdate
import java.util.concurrent.ConcurrentHashMap

/**
 * True from play until pause, the end or an error, also while waiting for the network.
 * [Player.isPlaying] is false during such a wait, so it does not say that playback is over.
 */
val Player.isUnderWay: Boolean
    get() = playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

/**
 * The app's players (music, videos, snaps, the studio's songs and movies) that are under way. App updates wait for all of them:
 * an update ends the app, and the playback with it.
 */
@UnstableApi
object Playing {
    private val players: MutableSet<Player> = ConcurrentHashMap.newKeySet()

    val any: Boolean get() = players.isNotEmpty()

    /** Counts [player] while it is under way, until [forget]. */
    fun watch(player: Player) {
        if (player.isUnderWay) players.add(player)
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                    if (player.isUnderWay) players.add(player) else forget(player)
                }
            }
        })
    }

    /** A player that stopped or is about to be released no longer holds back a waiting app update. */
    fun forget(player: Player) {
        if (players.remove(player)) SelfUpdate.idle()
    }
}
