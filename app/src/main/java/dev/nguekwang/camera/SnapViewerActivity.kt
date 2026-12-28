package dev.nguekwang.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import java.io.File

/** Shows the snaps one by one: photos as pictures, videos and audio with play controls. */
class SnapViewerActivity : AppCompatActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private lateinit var image: ImageView
    private lateinit var video: VideoView
    private lateinit var controls: MediaController
    private lateinit var counter: TextView
    private var snaps: List<File> = emptyList()
    private var index = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_snaps)
        image = findViewById(R.id.snap_image)
        video = findViewById(R.id.snap_video)
        counter = findViewById(R.id.snap_counter)
        val frame = findViewById<View>(R.id.snap_frame)
        controls = MediaController(this).apply { setAnchorView(frame) }
        video.setMediaController(controls)
        // An audio snap covers the video view with its mark: a tap there brings up the controls too.
        image.setOnClickListener { if (video.visibility == View.VISIBLE) controls.show() }
        findViewById<View>(R.id.snap_prev).setOnClickListener { go(index - 1) }
        findViewById<View>(R.id.snap_next).setOnClickListener { go(index + 1) }
        findViewById<View>(R.id.snap_delete).setOnClickListener { deleteCurrent() }
        findViewById<View>(R.id.snap_close).setOnClickListener { finish() }
        window.decorView.quiet()
        snaps = Snaps.list(this)
        go(snaps.lastIndex)
    }

    override fun onPause() {
        super.onPause()
        video.pause()
    }

    private fun go(next: Int) {
        video.stopPlayback()
        video.visibility = View.GONE
        controls.hide()
        if (snaps.isEmpty()) {
            image.setImageDrawable(null)
            counter.setText(R.string.no_snaps)
            return
        }
        index = next.coerceIn(0, snaps.lastIndex)
        val file = snaps[index]
        when {
            Snaps.isPhoto(file) -> {
                image.scaleType = ImageView.ScaleType.FIT_CENTER
                image.setImageBitmap(load(file))
            }
            else -> {
                if (Snaps.isAudio(file)) {
                    image.scaleType = ImageView.ScaleType.CENTER
                    image.setImageResource(R.drawable.ic_snap_audio)
                } else {
                    image.setImageDrawable(null)
                }
                image.visibility = if (Snaps.isAudio(file)) View.VISIBLE else View.GONE
                video.visibility = View.VISIBLE
                video.setVideoPath(file.path)
                video.setOnPreparedListener { controls.show(0) }
                video.start()
            }
        }
        if (Snaps.isPhoto(file)) image.visibility = View.VISIBLE
        counter.text = getString(R.string.snap_counter, index + 1, snaps.size)
    }

    private fun deleteCurrent() {
        if (snaps.isEmpty()) return
        video.stopPlayback()
        snaps[index].delete()
        snaps = Snaps.list(this)
        go(index)
    }

    private fun load(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / sample > MAX_SIDE || bounds.outHeight / sample > MAX_SIDE) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val degrees = runCatching { ExifInterface(file.path).rotationDegrees }.getOrDefault(0)
        if (degrees == 0) return bmp
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    private companion object {
        const val MAX_SIDE = 2000
    }
}
