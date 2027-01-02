package dev.nguekwang.vnitas.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.IBinder
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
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
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.MainActivity
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.data.db.Source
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
import java.util.UUID

/**
 * Playback in the background. The music's player lives here; the players of the other
 * screens (videos, snaps, the studio's songs and movies) are hosted through [ScreenPlayback]. A foreground media service with a
 * MediaSession, so the notification, lock screen, Bluetooth buttons
 * (AVRCP media keys arrive as standard session commands) and Android Auto
 * all control the same player.
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var exo: ExoPlayer
    private lateinit var monitor: AudioOutputMonitor
    private lateinit var notificationProvider: DefaultMediaNotificationProvider
    private var session: MediaLibrarySession? = null
    private val c get() = (application as App).container

    override fun onCreate() {
        super.onCreate()
        running = true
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
        Playing.watch(exo)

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
            // Every player here, also those that do not watch for this themselves.
            sessions.forEach { if (it.player.playWhenReady) it.player.pause() }
            savePosition()
        }

        // Output changes: pause at once when media audio leaves Bluetooth. Play again plays on.
        scope.launch {
            var previous: OutputRoute? = null
            monitor.state.map { it.route }.distinctUntilChanged().collect { route ->
                val from = previous
                previous = route
                if (PlaybackRules.mustPause(from, route, exo.playWhenReady)) {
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

        notificationProvider = DefaultMediaNotificationProvider.Builder(this).build()
        notificationProvider.setSmallIcon(R.drawable.ic_stat_music)
        setMediaNotificationProvider(notificationProvider)

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // An ID of its own: when the app is reopened at once, this service can start before the one
        // before it is gone, and two sessions with the same ID end the app.
        session = MediaLibrarySession.Builder(this, SessionPlayer(exo), LibraryCallback())
            .setId("music-${UUID.randomUUID()}")
            .setSessionActivity(open)
            .build()

        restoreQueue()
    }

    /**
     * A play button (Bluetooth, the notification) starts this service with startForegroundService,
     * and Android ends the app unless startForeground follows. Media3 calls it only once something
     * plays, which never happens with no saved queue or while a call holds the audio focus. So it
     * is called here first, whatever comes of the button.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent.isPlayButton) holdForeground()
        return super.onStartCommand(intent, flags, startId)
    }

    private val Intent?.isPlayButton: Boolean
        get() = this?.action == Intent.ACTION_MEDIA_BUTTON &&
            IntentCompat.getParcelableExtra(this, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)?.keyCode in PLAY_KEYS

    /** Media3's notification, if it is up. */
    private fun playerNotification(): Notification? = getSystemService(NotificationManager::class.java)
        .activeNotifications.firstOrNull { it.id == DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID }
        ?.notification?.takeIf { it.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }

    /** Foreground under Media3's own notification ID, so its notification takes the place of this one. */
    private fun holdForeground() {
        try {
            ServiceCompat.startForeground(
                this, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
                playerNotification() ?: startingNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } catch (e: IllegalStateException) {
            // Android 12 and later: not allowed from the background now.
            Log.w("PlaybackService", "not allowed in the foreground", e)
            return
        }
        scope.launch {
            delay(START_WAIT_MS)
            // Nothing came of the button: leave the foreground, and end if there is nothing to play.
            if (playerNotification() != null || sessions.any { it.player.isUnderWay }) return@launch
            ServiceCompat.stopForeground(this@PlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            if (exo.mediaItemCount == 0) stopSelf()
        }
    }

    /** Without text; Android 12 and later show it only if the start takes long. */
    private fun startingNotification(): Notification {
        val channel = notificationProvider.notificationChannelInfo
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel.id, channel.name, NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, channel.id)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .build()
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
        val byPath = c.repository.getMany(paths).associateBy { it.path }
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

    /** Hands this service to [ScreenPlayback]. Only this app's own process can use the binder. */
    inner class ScreenBinder : Binder() {
        val service: PlaybackService get() = this@PlaybackService
    }

    override fun onBind(intent: Intent?): IBinder? {
        val binder = super.onBind(intent)
        return if (intent?.action == ACTION_SCREEN) ScreenBinder() else binder
    }

    /** The session that played last: the one the notification shows. Null: the music's. */
    private var front: MediaSession? = null

    /**
     * Media3 has one notification for all sessions, and the last update wins. Updates of the
     * sessions that are not in [front] are dropped, so a paused one neither covers nor removes
     * the notification (and with it the foreground state) of the one that plays.
     */
    override fun onUpdateNotificationAsync(
        session: MediaSession, startInForegroundRequired: Boolean,
    ): ListenableFuture<Void?> {
        val added = isSessionAdded(session)
        if (added && session.player.isUnderWay) front = session
        if (session !== (front ?: this.session)) return Futures.immediateFuture(null)
        if (!added) front = null
        return super.onUpdateNotificationAsync(session, startInForegroundRequired)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        savePosition()
        // A video ends with the app's screens, as it did when it belonged to its own screen.
        c.video.close()
        if (!exo.playWhenReady || exo.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        savePosition()
        monitor.stop()
        session?.release()
        session = null
        Playing.forget(exo)
        exo.release()
        scope.cancel()
        super.onDestroy()
        running = false
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            com.google.common.util.concurrent.Futures.immediateFuture(
                LibraryResult.ofItem(MediaItems.folderItem(ROOT, "VNITAS"), params)
            )

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            val f = c.repository.get(mediaId)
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
                    MediaItems.folderItem(NODE_ALL, "\u266A"),
                )
                NODE_RECENT, NODE_ALL -> {
                    val source = when (parentId) {
                        NODE_RECENT -> Source.RECENT_PLAYED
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
            val byPath = c.repository.getMany(mediaItems.map { it.mediaId }).associateBy { it.path }
            mediaItems.mapNotNull { byPath[it.mediaId] }.map { MediaItems.playable(c, it) }.toMutableList()
        }

        /**
         * Bluetooth "play" with no active session, or the system's resumption
         * card: give back the last queue. 
         */
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val q = loadSavedQueue() ?: throw UnsupportedOperationException("no saved queue")
            MediaSession.MediaItemsWithStartPosition(q.first, q.second, q.third)
        }
    }

    companion object {
        private val PLAY_KEYS =
            setOf(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)

        /** How long a play button may take to start something. */
        const val START_WAIT_MS = 10_000L

        const val ROOT = "node:root"
        const val NODE_RECENT = "node:recent"
        const val NODE_ALL = "node:all"

        /** True while the service exists. */
        @Volatile var running = false
            private set

        /** Binds the service for [ScreenPlayback]. */
        const val ACTION_SCREEN = "dev.nguekwang.vnitas.playback.SCREEN"
    }
}
