package dev.nguekwang.vnitas.ui

import androidx.navigation.NavGraph.Companion.findStartDestination

import dev.nguekwang.vnitas.ui.common.Notices
import android.content.Context
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.data.work.WorkScheduler
import dev.nguekwang.vnitas.playback.MediaItems
import dev.nguekwang.vnitas.playback.WorkPlayers
import dev.nguekwang.vnitas.ui.video.VideoPlayerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What tapping things does, shared by every screen. */
@UnstableApi
/** 0 videos, 1 music, 2 photos, 3 folders (HorreaScreen). */
val horreaRow = androidx.compose.runtime.mutableIntStateOf(0)

val temperatioRow = androidx.compose.runtime.mutableIntStateOf(0)

class Actions(
    val c: AppContainer,
    val player: PlayerConnection,
    val nav: NavController,
    private val context: Context,
    private val scope: CoroutineScope,
    val snackbar: SnackbarHostState,
) {
    /** Which sub tab of temperatio is shown: 0 connections, 1 space, 2 history, 3 version. Kept while the app runs. */
    val temperatioSub = temperatioRow

    /** Which row of the horrea tab is shown. Kept while the app runs. */
    val horreaSub = horreaRow

    /** The players of the studio's songs and movies, which play on outside their editors. */
    val works = WorkPlayers(context) { message("\u26A0") }

    /** Shows the horrea tab on row [sub], the way the bottom bar opens a tab. */
    fun openHorrea(sub: Int) {
        horreaSub.intValue = sub
        openTab("horrea")
    }

    /** Opens a bottom tab by its route, keeping each tab's own back stack. */
    fun openTab(route: String) {
        val from = nav.currentBackStackEntry?.id
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        tabSwitch = from to nav.currentBackStackEntry?.id
    }

    /** The screens the last tab switch went from and to. */
    private var tabSwitch: Pair<String?, String?>? = null

    /** Tabs lie side by side, so switching between them does not slide; opening and closing a screen does. */
    fun isTabSwitch(from: NavBackStackEntry, to: NavBackStackEntry) = tabSwitch == from.id to to.id

    /** Opens [route]; "horrea/{n}" switches the horrea tab's row instead of opening a screen. */
    fun go(route: String) {
        if (route.startsWith("horrea/")) openHorrea(route.removePrefix("horrea/").toInt()) else nav.navigate(route)
    }

    fun message(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    /** Runs a suspending action and shows its error, if any, in plain words. Success shows nothing. */
    fun run(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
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
            // A PDF and text on this phone have viewers of their own; on B2 they have none yet.
            MediaKind.OTHER -> when {
                !dev.nguekwang.vnitas.data.local.LocalMedia.isLocal(file.path) -> message(Notices.NO_PREVIEW)
                file.ext == "pdf" -> nav.navigate(pdfRoute(file.path))
                dev.nguekwang.vnitas.studio.DocLang.known(file.name) && file.size <= dev.nguekwang.vnitas.studio.DocStore.MAX_TEXT ->
                    nav.navigate(dev.nguekwang.vnitas.studio.fileDocRoute(file.path))
                else -> message(Notices.NO_PREVIEW)
            }
        }
    }

    fun openVideo(file: MediaFile) {
        context.startActivity(Intent(context, VideoPlayerActivity::class.java).putExtra(VideoPlayerActivity.EXTRA_PATH, file.path))
    }

    /** The bar's video: its player screen comes up from the bottom, over the screen that stays. */
    fun openDockedVideo() {
        context.startActivity(
            Intent(context, VideoPlayerActivity::class.java),
            android.app.ActivityOptions.makeCustomAnimation(context, dev.nguekwang.vnitas.R.anim.slide_up, dev.nguekwang.vnitas.R.anim.slide_stay).toBundle(),
        )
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
            message(Notices.CONNECTING)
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
    }

    fun syncNow() {
        WorkScheduler.syncNow(context)
    }
}
