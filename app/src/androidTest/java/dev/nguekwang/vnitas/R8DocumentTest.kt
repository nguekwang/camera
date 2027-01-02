package dev.nguekwang.vnitas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads a picture with text on the r8check build (the release build after R8). ML Kit finds its
 * parts by name at run time, so what R8 removes from it fails only here or on the phone.
 */
@RunWith(AndroidJUnit4::class)
class R8DocumentTest {
    @Test
    fun readsTheTextInAPicture() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val picture = File(app.cacheDir, "document-test.png")
        val page = Bitmap.createBitmap(1000, 400, Bitmap.Config.ARGB_8888)
        Canvas(page).apply {
            drawColor(Color.WHITE)
            drawText("HELLO 123", 100f, 240f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 140f })
        }
        picture.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }

        var text: String? = null
        val done = CountDownLatch(1)
        instrumentation.runOnMainSync {
            DocumentReader.read(app, Uri.fromFile(picture)) {
                text = it
                done.countDown()
            }
        }
        val answered = done.await(60, TimeUnit.SECONDS)
        picture.delete()
        assertTrue("No answer from the text reader", answered)
        assertEquals("HELLO 123", text)
    }
}
