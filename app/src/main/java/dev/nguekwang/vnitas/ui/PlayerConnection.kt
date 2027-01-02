package dev.nguekwang.vnitas.ui

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.nguekwang.vnitas.playback.PlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlaying(
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artUri: Uri? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val buffering: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queueSize: Int = 0,
    val error: String? = null,
)

/** The screens' MediaController to the playback service. */
@UnstableApi
class PlayerConnection(private val context: Context) {
    private var future: ListenableFuture<MediaController>? = null
    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = _controller.asStateFlow()
    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = update(player)
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            c.addListener(listener)
            _controller.value = c
            update(c)
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        _controller.value?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        _controller.value = null
    }

    private fun update(p: Player) {
        _state.value = nowPlaying(p)
    }

    /** Replaces the queue and starts playback (the service checks the Bluetooth rule). */
    fun playQueue(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        val c = _controller.value ?: return
        c.setMediaItems(items, startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), startPositionMs)
        c.prepare()
        c.play()
    }

    fun togglePlay() {
        _controller.value?.togglePlay()
    }

    fun retry() {
        val c = _controller.value ?: return
        c.prepare()
        c.play()
    }
}

/** What [p] plays now, for the bar above the tabs and the players: the music's and the video's. */
fun nowPlaying(p: Player): NowPlaying {
    val md = p.mediaMetadata
    return NowPlaying(
        mediaId = p.currentMediaItem?.mediaId,
        title = (md.displayTitle ?: md.title ?: "").toString(),
        artist = (md.artist ?: "").toString(),
        album = (md.albumTitle ?: "").toString(),
        artUri = md.artworkUri,
        isPlaying = p.isPlaying,
        playWhenReady = p.playWhenReady,
        buffering = p.playbackState == Player.STATE_BUFFERING,
        durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0,
        shuffle = p.shuffleModeEnabled,
        repeatMode = p.repeatMode,
        hasNext = p.hasNextMediaItem(),
        hasPrevious = p.hasPreviousMediaItem(),
        queueSize = p.mediaItemCount,
        error = p.playerError?.let { dev.nguekwang.vnitas.core.ErrorText.of(it) },
    )
}

/** Pauses what plays, or plays on what is paused. */
fun Player.togglePlay() {
    if (playWhenReady) pause() else {
        if (playbackState == Player.STATE_IDLE) prepare()
        play()
    }
}
