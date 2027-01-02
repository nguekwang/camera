package dev.nguekwang.vnitas.playback

import android.app.Activity
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import dev.nguekwang.vnitas.MainActivity
import java.util.UUID

/**
 * Keeps the [player] of a screen (a video, the snaps, the studio's songs and movies) playing
 * while the screen is not in front and while the phone sleeps:
 * [PlaybackService] holds its session, so it gets the same foreground service, notification,
 * lock screen and Bluetooth controls as the music. The player still belongs to its screen, or to
 * [WorkPlayers] for the studio's works; the owner calls [close] before it releases the player. A tap on the notification opens [screen].
 */
@UnstableApi
class ScreenPlayback(context: Context, private val player: Player, screen: Class<out Activity>) : ServiceConnection {
    private val app = context.applicationContext
    private var service: PlaybackService? = null
    private var closed = false

    /** Keeps the processor awake while [player] is under way: not every player does that itself. */
    private val awake = app.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vnitas:playback").apply { setReferenceCounted(false) }

    private val listener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (player.isUnderWay) awake.acquire() else awake.release()
        }
    }

    private val session = MediaSession.Builder(app, SessionPlayer(player))
        .setId("screen-${UUID.randomUUID()}")
        .setSessionActivity(
            PendingIntent.getActivity(
                app, 1,
                Intent(app, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )
        .build()

    init {
        Playing.watch(player)
        if (player.isUnderWay) awake.acquire()
        player.addListener(listener)
        app.bindService(
            Intent(app, PlaybackService::class.java).setAction(PlaybackService.ACTION_SCREEN), this, Context.BIND_AUTO_CREATE,
        )
    }

    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
        if (closed) return
        service = (binder as? PlaybackService.ScreenBinder)?.service
        service?.addSession(session)
    }

    override fun onServiceDisconnected(name: ComponentName?) {
        service = null
    }

    fun close() {
        if (closed) return
        closed = true
        player.removeListener(listener)
        awake.release()
        Playing.forget(player)
        service?.let { if (it.isSessionAdded(session)) it.removeSession(session) }
        service = null
        session.release()
        app.unbindService(this)
    }
}

/**
 * Hosts [player] for a Compose screen of [MainActivity], and releases it when the screen closes
 * (the studio's works play on instead: [WorkPlayers]).
 * [listener] hears what happens to it, also from the notification or by another app.
 */
@UnstableApi
@Composable
fun HostPlayback(player: Player, listener: Player.Listener) {
    val context = LocalContext.current
    DisposableEffect(player) {
        val playback = ScreenPlayback(context, player, MainActivity::class.java)
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            playback.close()
            player.release()
        }
    }
}
