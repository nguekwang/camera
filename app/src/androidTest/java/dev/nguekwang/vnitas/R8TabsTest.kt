package dev.nguekwang.vnitas

import android.Manifest
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs on an emulator against the r8check build (the release build after R8), so code that R8
 * removed or renamed but is still needed shows up as a crash here, not on the phone.
 * Opens every bottom tab, then goes back to fons.
 */
@RunWith(AndroidJUnit4::class)
class R8TabsTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        ))
        .around(compose)

    @Test
    fun everyTabOpens() {
        for (tab in listOf(Tab.OFFICINA, Tab.HORREA, Tab.TEMPERATIO, Tab.FONS)) {
            compose.onNodeWithContentDescription(tab.label).performClick()
            compose.waitForIdle()
        }
    }

    /** net:// opens from horrea, and yt-dlp with its Python runs on this device after R8. */
    @Test
    fun netRuns() {
        compose.onNodeWithContentDescription(Tab.HORREA.label).performClick()
        compose.onNodeWithText("net://").performClick()
        compose.waitForIdle()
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
        val out = YoutubeDL.execute(request, null, null).out
        assertTrue(out, File(dir, "media.m4a").length() > 0)
    }
}
