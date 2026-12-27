package dev.nguekwang.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import java.io.File

class SnapViewerActivity : AppCompatActivity() {
    private lateinit var image: ImageView
    private lateinit var counter: TextView
    private var snaps: List<File> = emptyList()
    private var index = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_snaps)
        image = findViewById(R.id.snap_image)
        counter = findViewById(R.id.snap_counter)
        findViewById<Button>(R.id.snap_prev).setOnClickListener { go(index - 1) }
        findViewById<Button>(R.id.snap_next).setOnClickListener { go(index + 1) }
        findViewById<Button>(R.id.snap_delete).setOnClickListener { deleteCurrent() }
        findViewById<Button>(R.id.snap_close).setOnClickListener { finish() }
        window.decorView.quiet()
        snaps = Snaps.list(this)
        go(snaps.lastIndex)
    }

    private fun go(next: Int) {
        if (snaps.isEmpty()) {
            image.setImageDrawable(null)
            counter.setText(R.string.no_snaps)
            return
        }
        index = next.coerceIn(0, snaps.lastIndex)
        image.setImageBitmap(load(snaps[index]))
        counter.text = getString(R.string.snap_counter, index + 1, snaps.size)
    }

    private fun deleteCurrent() {
        if (snaps.isEmpty()) return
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
