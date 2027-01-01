package dev.nguekwang.vnitas.playback

import android.app.Activity
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import java.util.UUID

/**
 * Keeps the [player] of a screen (a video, the snaps) playing while the screen is not in front:
 * [PlaybackService] holds its session, so it gets the same foreground service, notification,
 * lock screen and Bluetooth controls as the music. The screen still owns the player; it calls
 * [close] before it releases the player. A tap on the notification opens [screen].
 */
@UnstableApi
class ScreenPlayback(context: Context, player: Player, screen: Class<out Activity>) : ServiceConnection {
    private val app = context.applicationContext
    private var service: PlaybackService? = null
    private var closed = false

    private val session = MediaSession.Builder(app, player)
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
        service?.let { if (it.isSessionAdded(session)) it.removeSession(session) }
        service = null
        session.release()
        app.unbindService(this)
    }
}
