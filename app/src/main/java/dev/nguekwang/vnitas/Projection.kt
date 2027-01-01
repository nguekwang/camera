package dev.nguekwang.vnitas

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.service.quicksettings.TileService
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * The parts shared by every Quick Settings capture (screenshot, screen recording, audio capture):
 * opening the invisible permission screen from the tile, asking for screen capture, handing the
 * answer to the service, the foreground notification, the screen size and where the file goes.
 */
object Projection {
    private const val EXTRA_CODE = "code"
    private const val EXTRA_DATA = "data"

    /** The folder a capture is saved in: the event folder while an event runs, otherwise the screenshot folder, otherwise the save folder. */
    fun folder(context: Context): Uri? = EventStore(context).current?.folder
        ?: SaveFolder(context, SaveFolder.SCREENSHOTS).uri?.let(SaveFolder::rootDocument)
        ?: SaveFolder(context, SaveFolder.ROOT).uri?.let(SaveFolder::rootDocument)

    /** The real size and density of the screen. */
    fun metrics(context: Context): DisplayMetrics = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        context.getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(it)
    }

    /** Puts the answer to the screen capture question on the intent that starts a service. */
    fun put(intent: Intent, code: Int, data: Intent): Intent = intent.putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)

    /** Turns the answer put by [put] into a running projection, or null. */
    fun open(context: Context, intent: Intent?): MediaProjection? {
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA) ?: return null
        val code = intent.getIntExtra(EXTRA_CODE, 0)
        return context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data)
    }

    /** Asks Android for permission to capture the screen; the answer comes to onActivityResult with [request]. */
    fun ask(activity: Activity, request: Int) {
        val manager = activity.getSystemService(MediaProjectionManager::class.java)
        @Suppress("DEPRECATION")
        activity.startActivityForResult(manager.createScreenCaptureIntent(), request)
    }

    /** Closes the invisible permission screen without an animation. */
    fun close(activity: Activity) {
        activity.finish()
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(0, 0)
    }

    /** Opens [intent] from a Quick Settings tile and closes the shade. */
    fun openFromTile(tile: TileService, intent: Intent, request: Int = 0) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                tile, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            tile.startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            tile.startActivityAndCollapse(intent)
        }
    }

    /** Puts the service in the foreground with a quiet notification on [channel], as Android requires for screen capture. */
    fun foreground(service: Service, id: Int, channel: String, channelName: String, build: Notification.Builder.() -> Unit) {
        service.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_LOW)
        )
        val notification = Notification.Builder(service, channel).apply(build).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            service.startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            service.startForeground(id, notification)
        }
    }

    /**
     * A failure of a capture that runs with no screen of the app (owner, 2027-01-01: in the
     * notifications, not an Android Toast). Silent: the channel has low importance, so no sound.
     */
    fun failure(context: Context, text: CharSequence) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(FAILURE_CHANNEL, "Failures", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(context, FAILURE_CHANNEL)
            .setSmallIcon(R.drawable.ic_warning)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify((System.currentTimeMillis() and 0xffff).toInt() + FAILURE_ID_BASE, n) }
    }

    private const val FAILURE_CHANNEL = "failures"
    private const val FAILURE_ID_BASE = 40000
}
