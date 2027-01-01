package dev.nguekwang.vnitas.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import dev.nguekwang.vnitas.SelfUpdate
import java.util.concurrent.ConcurrentHashMap

/**
 * True from play until pause, the end or an error, also while waiting for the network.
 * [Player.isPlaying] is false during such a wait, so it does not say that playback is over.
 */
val Player.isUnderWay: Boolean
    get() = playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

/**
 * The app's players (music, videos, snaps) that are under way. App updates wait for all of them:
 * an update ends the app, and the playback with it.
 */
@UnstableApi
object Playing {
    private val players: MutableSet<Player> = ConcurrentHashMap.newKeySet()

    val any: Boolean get() = players.isNotEmpty()

    fun watch(player: ExoPlayer) {
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                    if (player.isUnderWay) players.add(player) else over(player)
                }
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onPlayerReleased(eventTime: AnalyticsListener.EventTime) = over(player)
        })
    }

    /** A player that stopped no longer holds back a waiting app update. */
    private fun over(player: Player) {
        if (players.remove(player)) SelfUpdate.idle()
    }
}
