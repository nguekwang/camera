package dev.nguekwang.vnitas

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs on an emulator against the r8check build (the release build after R8), so code that R8
 * removed or renamed but is still needed shows up as a crash here, not on the phone.
 * Opens every bottom tab, then goes back to fons. It presses from outside ([PhoneTest]): Compose's
 * own test tools need much of Compose that R8 removes.
 */
@RunWith(AndroidJUnit4::class)
class R8TabsTest : PhoneTest() {
    @Test
    fun everyTabOpens() {
        grantAll()
        offline()
        openApp()
        for (tab in listOf("indago", "officina", "horrea", "temperatio", "fons")) press(tab)
    }

    /** yt-dlp is unpacked and started after R8. Only on an arm64 phone does its Python really run. */
    @Test
    fun netRuns() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        YoutubeDL.init(context)
        FFmpeg.init(context)
        // No network: yt-dlp reads a file on the device, and FFmpeg takes its sound out.
        val dir = File(context.cacheDir, "net-test").apply { deleteRecursively(); mkdirs() }
        val clip = File(dir, "clip.mp4")
        InstrumentationRegistry.getInstrumentation().context.assets.open("clip.mp4").use { from -> clip.outputStream().use { from.copyTo(it) } }
        val request = YoutubeDLRequest("file://${clip.absolutePath}")
            .addOption("--enable-file-urls").addOption("-x").addOption("--audio-format", "m4a")
            .addOption("--embed-metadata").addOption("-o", "${dir.absolutePath}/media.%(ext)s")
        try {
            val out = YoutubeDL.execute(request, null, null).out
            assertTrue(out, File(dir, "media.m4a").length() > 0)
        } catch (e: YoutubeDLException) {
            // The emulator's ARM translation loads Python's arm64 libraries into itself and stops.
            // All of the app's own code before that has run; any other error is a failure.
            if (Build.SUPPORTED_ABIS.first() == "arm64-v8a" || "is for EM_AARCH64" !in e.message.orEmpty()) throw e
        }
    }
}
