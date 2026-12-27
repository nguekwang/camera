package dev.nguekwang.media.ui

import android.content.Context
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import dev.nguekwang.media.AppContainer
import dev.nguekwang.media.core.ErrorText
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.data.db.FileQuery
import dev.nguekwang.media.data.db.MediaFile
import dev.nguekwang.media.data.work.WorkScheduler
import dev.nguekwang.media.playback.MediaItems
import dev.nguekwang.media.ui.video.VideoPlayerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What tapping things does, shared by every screen. */
@UnstableApi
class Actions(
    val c: AppContainer,
    val player: PlayerConnection,
    val nav: NavController,
    private val context: Context,
    private val scope: CoroutineScope,
    val snackbar: SnackbarHostState,
) {
    fun message(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    /** Runs a suspending action and shows its error, if any, in plain words. */
    fun run(done: String? = null, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                if (done != null) snackbar.showSnackbar(done)
            } catch (e: Exception) {
                snackbar.showSnackbar(ErrorText.of(e))
            }
        }
    }

    /** Opens a file from a list made by [query], where it is at [index]. */
    fun open(file: MediaFile, query: FileQuery?, index: Int) {
        when (file.mediaKind) {
            MediaKind.VIDEO -> openVideo(file)
            MediaKind.AUDIO -> if (query != null) playMusic(query, index, file) else playTracks(listOf(file), 0)
            MediaKind.IMAGE -> {
                val id = QueryHolder.put(query ?: FileQuery(kinds = setOf(MediaKind.IMAGE), parent = file.parent))
                nav.navigate("photo/$id/${if (query != null) index else -1}?path=${android.net.Uri.encode(file.path)}")
            }
            MediaKind.OTHER -> message("このファイルはプレビューできません。長押しでダウンロードなどができます")
        }
    }

    fun openVideo(file: MediaFile) {
        context.startActivity(Intent(context, VideoPlayerActivity::class.java).putExtra(VideoPlayerActivity.EXTRA_PATH, file.path))
    }

    /**
     * Plays the music of [query] starting at [index]. The queue holds up to
     * 1000 songs around the chosen one, so huge libraries stay light.
     */
    fun playMusic(query: FileQuery, index: Int, file: MediaFile? = null) = run {
        val from = (index - 500).coerceAtLeast(0)
        var list = c.repository.list(query.copy(limit = from + 1000)).drop(from)
        var start = index - from
        if (file != null && list.getOrNull(start)?.path != file.path) start = list.indexOfFirst { it.path == file.path }
        if (start < 0) {
            // Not in the loaded window: play just this song rather than a wrong one.
            list = listOfNotNull(file)
            start = 0
        }
        startQueue(list, start, shuffle = false)
    }

    fun playTracks(tracks: List<MediaFile>, index: Int, shuffle: Boolean = false) = run { startQueue(tracks, index, shuffle) }

    private suspend fun startQueue(tracks: List<MediaFile>, index: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        if (player.controller.value == null) {
            message("再生サービスに接続中です。もう一度お試しください")
            return
        }
        val items = tracks.map { MediaItems.playable(c, it) }
        val start = if (shuffle) (tracks.indices).random() else index
        val pos = c.repository.position(tracks[start].path)
        player.controller.value?.shuffleModeEnabled = shuffle || c.settings.current().shuffle
        player.playQueue(items, start, pos)
    }

    fun download(files: List<MediaFile>) {
        files.forEach { WorkScheduler.download(context, it.path) }
        message("${files.size}件のダウンロードを始めました")
    }

    fun syncNow() {
        WorkScheduler.syncNow(context)
        message("B2の一覧を更新しています")
    }
}
