package dev.nguekwang.vnitas.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.MainActivity

/** The player of one studio work (a song or a movie), with what belongs to it. */
interface WorkPlayer {
    val player: Player

    /** Releases [player] and what belongs to it. */
    fun release()
}

/**
 * The players of the studio's works. They belong to the app's screen and not to the editors, so a
 * work that plays goes on when its editor closes and another tab opens; opening the work again
 * finds the same player. A player left behind is released when it ends or fails, or when another
 * work plays. Paused from the notification it stays, so the notification can play it on.
 * [onError] hears of playback that failed, in an editor or left behind. Main thread only.
 */
@UnstableApi
class WorkPlayers(private val context: Context, private val onError: () -> Unit) {
    private inner class Entry(val work: WorkPlayer) : Player.Listener {
        val playback = ScreenPlayback(context, work.player, MainActivity::class.java)

        /** How many editors show it: two for a moment when a work is reopened while its editor slides out. */
        var editors = 0
        val over get() = work.player.playbackState.let { it == Player.STATE_IDLE || it == Player.STATE_ENDED }

        init {
            work.player.addListener(this)
        }

        override fun onPlayerError(error: PlaybackException) = onError()

        override fun onEvents(player: Player, events: Player.Events) {
            // Later: a player is not released from inside its own event.
            handler.post(::sweep)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val entries = mutableMapOf<String, Entry>()

    /** The player of the work [key]: the one that is there, or a new one. */
    @Suppress("UNCHECKED_CAST")
    fun <T : WorkPlayer> open(key: String, create: () -> T): T = entries.getOrPut(key) { Entry(create()) }.work as T

    fun enter(key: String) {
        entries[key]?.let { it.editors++ }
    }

    /** An editor of [key] closed: what is under way plays on, anything else is released. */
    fun leave(key: String) {
        val entry = entries[key] ?: return
        entry.editors--
        if (entry.editors <= 0 && !entry.work.player.isUnderWay) close(key)
    }

    /** Ends the playback of [key], for example because the work is deleted. */
    fun close(key: String) {
        val entry = entries.remove(key) ?: return
        entry.work.player.removeListener(entry)
        entry.playback.close()
        entry.work.release()
    }

    fun closeAll() = entries.keys.toList().forEach(::close)

    /** Releases the players left behind that are over, or that another work took over from. */
    private fun sweep() {
        for ((key, entry) in entries.toMap()) {
            if (entry.editors > 0) continue
            if (entry.over || entries.values.any { it !== entry && it.work.player.isUnderWay }) close(key)
        }
    }
}

/** The player of the work [key] for its editor, which leaves it to [works] when it closes. */
@UnstableApi
@Composable
fun <T : WorkPlayer> rememberWorkPlayer(works: WorkPlayers, key: String, create: () -> T): T {
    val player = remember(key) { works.open(key, create) }
    DisposableEffect(key) {
        works.enter(key)
        onDispose { works.leave(key) }
    }
    return player
}
