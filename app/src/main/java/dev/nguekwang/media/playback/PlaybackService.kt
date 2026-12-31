package dev.nguekwang.media.playback

import android.app.PendingIntent
import android.content.Intent
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import dev.nguekwang.media.App
import dev.nguekwang.media.MainActivity
import dev.nguekwang.camera.R
import dev.nguekwang.media.core.ErrorText
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.data.db.FileQuery
import dev.nguekwang.media.data.db.SortOrder
import dev.nguekwang.media.data.db.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Music playback in the background: a foreground media service with a
 * MediaSession, so the notification, lock screen, Bluetooth buttons
 * (AVRCP media keys arrive as standard session commands) and Android Auto
 * all control the same player.
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var exo: ExoPlayer
    private lateinit var gate: BluetoothGatePlayer
    private lateinit var monitor: AudioOutputMonitor
    private var session: MediaLibrarySession? = null
    @Volatile private var bluetoothRequired = true
    private val c get() = (application as App).container
    private var lastBlockedToast = 0L

    override fun onCreate() {
        super.onCreate()
        running = true
        bluetoothRequired = kotlinx.coroutines.runBlocking { c.settings.current().bluetoothRequired }
        monitor = AudioOutputMonitor(this)
        monitor.start()

        exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(c.mediaDataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        gate = BluetoothGatePlayer(
            exo,
            allowStart = { PlaybackRules.canStart(monitor.refresh().route, bluetoothRequired) },
            onBlocked = { blocked() },
        )

        exo.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem ?: return
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED || exo.playWhenReady) {
                    scope.launch { c.repository.recordPlay(mediaItem.mediaId) }
                }
                saveQueue()
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveQueue()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) savePosition()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                scope.launch { c.settings.setShuffle(shuffleModeEnabled) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                scope.launch { c.settings.setRepeatMode(repeatMode) }
            }

            override fun onPlayerError(error: PlaybackException) {
                savePosition()
                c.notices.post(ErrorText.of(error))
            }
        })

        monitor.onBecomingNoisy = {
            if (exo.playWhenReady) {
                exo.pause()
                savePosition()
            }
        }

        // Output changes: pause at once when media audio leaves Bluetooth.
        scope.launch {
            monitor.state.map { it.route }.distinctUntilChanged().collect { route ->
                if (PlaybackRules.mustPause(route, bluetoothRequired, exo.playWhenReady)) {
                    exo.pause()
                    savePosition()
                    c.notices.post(PlaybackRules.PAUSED_MESSAGE)
                }
            }
        }
        // Safety net: re-check the routing every second while playing, and
        // save the position every 5 seconds.
        scope.launch {
            var tick = 0
            while (isActive) {
                delay(1000)
                if (exo.playWhenReady) {
                    monitor.refresh()
                    if (++tick % 5 == 0) savePosition()
                }
            }
        }
        scope.launch {
            c.settings.flow.map { it.bluetoothRequired }.distinctUntilChanged().collect { bluetoothRequired = it }
        }

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this).build()
        notificationProvider.setSmallIcon(R.drawable.ic_stat_music)
        setMediaNotificationProvider(notificationProvider)

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, gate, LibraryCallback())
            .setSessionActivity(open)
            .build()

        restoreQueue()
    }

    private fun blocked() {
        c.notices.post(PlaybackRules.BLOCKED_MESSAGE)
        val now = System.currentTimeMillis()
        if (now - lastBlockedToast > 3000) {
            lastBlockedToast = now
            Toast.makeText(this, PlaybackRules.BLOCKED_MESSAGE, Toast.LENGTH_SHORT).show()
        }
    }

    /** Puts the last queue back, paused. Nothing starts playing by itself. */
    private fun restoreQueue() {
        scope.launch {
            val s = c.settings.current()
            exo.shuffleModeEnabled = s.shuffle
            exo.repeatMode = s.repeatMode
            if (exo.mediaItemCount > 0) return@launch
            val items = loadSavedQueue() ?: return@launch
            exo.setMediaItems(items.first, items.second, items.third)
            exo.playWhenReady = false
        }
    }

    private suspend fun loadSavedQueue(): Triple<List<MediaItem>, Int, Long>? {
        val paths = c.db.queue().paths()
        if (paths.isEmpty()) return null
        val byPath = c.db.files().getMany(paths).associateBy { it.path }
        val items = paths.mapNotNull { byPath[it] }.map { MediaItems.playable(c, it) }
        if (items.isEmpty()) return null
        val prefs = getSharedPreferences("runtime", MODE_PRIVATE)
        val current = prefs.getString("queue_current", null)
        val index = items.indexOfFirst { it.mediaId == current }.coerceAtLeast(0)
        val pos = c.repository.position(items[index].mediaId)
        return Triple(items, index, pos)
    }

    private fun saveQueue() {
        val ids = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it).mediaId }
        val current = exo.currentMediaItem?.mediaId
        getSharedPreferences("runtime", MODE_PRIVATE).edit().putString("queue_current", current).apply()
        scope.launch { c.db.queue().replace(ids) }
    }

    private fun savePosition() {
        val item = exo.currentMediaItem ?: return
        val pos = exo.currentPosition
        val dur = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0
        getSharedPreferences("runtime", MODE_PRIVATE).edit().putString("queue_current", item.mediaId).apply()
        scope.launch { c.repository.savePosition(item.mediaId, pos, dur) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        savePosition()
        if (!exo.playWhenReady || exo.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        savePosition()
        monitor.stop()
        session?.release()
        session = null
        exo.release()
        scope.cancel()
        super.onDestroy()
        running = false
        dev.nguekwang.media.Host.onPlaybackIdle()
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            com.google.common.util.concurrent.Futures.immediateFuture(
                LibraryResult.ofItem(MediaItems.folderItem(ROOT, "Promus"), params)
            )

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            val f = c.db.files().get(mediaId)
            if (f == null) LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE)
            else LibraryResult.ofItem(MediaItems.playable(c, f), null)
        }

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val children: List<MediaItem> = when (parentId) {
                ROOT -> listOf(
                    MediaItems.folderItem(NODE_RECENT, "\u25F7"),
                    MediaItems.folderItem(NODE_FAVORITES, "\u2605"),
                    MediaItems.folderItem(NODE_ALL, "\u266A"),
                )
                NODE_RECENT, NODE_FAVORITES, NODE_ALL -> {
                    val source = when (parentId) {
                        NODE_RECENT -> Source.RECENT_PLAYED
                        NODE_FAVORITES -> Source.FAVORITES
                        else -> Source.ALL
                    }
                    val size = pageSize.coerceIn(1, 500)
                    c.repository.list(FileQuery(kinds = setOf(MediaKind.AUDIO), source = source, sort = SortOrder.NAME, limit = size * (page + 1)))
                        .drop(page * size)
                        .map { MediaItems.playable(c, it) }
                }
                else -> emptyList()
            }
            LibraryResult.ofItemList(ImmutableList.copyOf(children), params)
        }

        /** Items from controllers carry only ids; resolve them to playable items here. */
        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            val byPath = c.db.files().getMany(mediaItems.map { it.mediaId }).associateBy { it.path }
            mediaItems.mapNotNull { byPath[it.mediaId] }.map { MediaItems.playable(c, it) }.toMutableList()
        }

        /**
         * Bluetooth "play" with no active session, or the system's resumption
         * card: give back the last queue. Playing still goes through the gate.
         */
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val q = loadSavedQueue() ?: throw UnsupportedOperationException("no saved queue")
            MediaSession.MediaItemsWithStartPosition(q.first, q.second, q.third)
        }
    }

    companion object {
        const val ROOT = "node:root"
        const val NODE_RECENT = "node:recent"
        const val NODE_FAVORITES = "node:favorites"
        const val NODE_ALL = "node:all"

        /** True while the service exists; app updates wait until it is gone. */
        @Volatile var running = false
            private set
    }
}
