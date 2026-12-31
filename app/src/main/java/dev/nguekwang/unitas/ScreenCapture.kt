package dev.nguekwang.unitas

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.service.quicksettings.TileService
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast

/** The "Screenshot" button in Quick Settings: opens [ScreenshotActivity]. */
class ScreenshotTile : TileService() {
    override fun onClick() {
        Projection.openFromTile(this, Intent(this, ScreenshotActivity::class.java))
    }
}

/** Invisible: asks Android for permission to capture the screen, then hands over to [ScreenshotService]. */
class ScreenshotActivity : Activity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Projection.ask(this, REQUEST)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST && resultCode == RESULT_OK && data != null) {
            ScreenshotService.start(this, resultCode, data)
        }
        Projection.close(this)
    }

    private companion object {
        const val REQUEST = 1
    }
}

/**
 * Takes one screenshot with MediaProjection and saves it as PNG: into the event folder
 * while an event runs, otherwise into the screenshot folder (Shots), otherwise the save folder.
 */
class ScreenshotService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var done = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        if (projection != null) {
            stopSelf()
            return START_NOT_STICKY
        }
        projection = Projection.open(this, intent)?.also {
            it.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() = finish()
            }, main)
        }
        if (projection == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Wait for the permission dialog and the notification shade to leave the screen.
        main.postDelayed(::capture, DELAY_MS)
        return START_NOT_STICKY
    }

    private fun capture() {
        val proj = projection ?: return
        val metrics = Projection.metrics(this)
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val worker = HandlerThread("screenshot").also { it.start() }
        thread = worker
        val imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = imageReader
        imageReader.setOnImageAvailableListener({ r ->
            if (done) return@setOnImageAvailableListener
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            done = true
            val bitmap = try {
                val plane = image.planes[0]
                val rowPixels = plane.rowStride / plane.pixelStride
                val padded = Bitmap.createBitmap(rowPixels, h, Bitmap.Config.ARGB_8888)
                padded.copyPixelsFromBuffer(plane.buffer)
                Bitmap.createBitmap(padded, 0, 0, w, h)
            } finally {
                image.close()
            }
            val problem = save(bitmap)
            main.post {
                // Silent when it worked: only a failure is told.
                if (problem != null) Toast.makeText(this, problem, Toast.LENGTH_SHORT).show()
                finish()
            }
        }, Handler(worker.looper))
        display = proj.createVirtualDisplay(
            "screenshot", w, h, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader.surface, null, null
        )
    }

    /** Saves the picture; returns what went wrong, or null when it was saved. */
    private fun save(bitmap: Bitmap): String? {
        val name = FileNaming.screenshotName()
        val parent: Uri = Projection.folder(this) ?: return getString(R.string.shot_no_folder)
        val doc = runCatching { Docs.create(this, parent, FileNaming.SCREENSHOT_MIME, name) }.getOrNull()
            ?: return getString(R.string.save_failed, name)
        val ok = runCatching {
            contentResolver.openOutputStream(doc)!!.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }.getOrDefault(false)
        if (!ok) {
            Docs.delete(this, doc)
            return getString(R.string.save_failed, name)
        }
        return null
    }

    private fun finish() {
        display?.release()
        display = null
        reader?.close()
        reader = null
        projection?.stop()
        projection = null
        thread?.quitSafely()
        thread = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (projection != null) finish()
        super.onDestroy()
    }

    private fun goForeground() {
        Projection.foreground(this, NOTIFICATION_ID, CHANNEL, getString(R.string.shot_channel)) {
            setSmallIcon(android.R.drawable.ic_menu_camera)
            setContentTitle(getString(R.string.shot_taking))
        }
    }

    companion object {
        private const val CHANNEL = "screenshot"
        private const val NOTIFICATION_ID = 1
        private const val DELAY_MS = 700L

        fun start(context: Context, code: Int, data: Intent) {
            context.startForegroundService(Projection.put(Intent(context, ScreenshotService::class.java), code, data))
        }
    }
}
