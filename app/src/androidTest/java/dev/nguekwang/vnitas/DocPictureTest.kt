package dev.nguekwang.vnitas

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs on an emulator: the document preview is a WebView that may load nothing, and the app hands
 * it the document's pictures. Only a real WebView shows whether it asks for them and draws them.
 */
@RunWith(AndroidJUnit4::class)
class DocPictureTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val picture = File(app.cacheDir, "doc picture.png")
    private val doc = File(app.filesDir, "studio/doc/picture-test.md")

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        ))
        .around(compose)

    @After fun clean() {
        doc.delete()
        picture.delete()
    }

    @Test
    fun previewDrawsAPicture() {
        picture.outputStream().use { out ->
            Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        doc.parentFile!!.mkdirs()
        doc.writeText("![x](local://${picture.absolutePath.replace(" ", "%20")})\n")

        compose.onNodeWithContentDescription(Tab.OFFICINA.label).performClick()
        compose.onNodeWithContentDescription("doc").performClick()
        compose.onNodeWithText(doc.name).performClick()
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithContentDescription("Preview").assertExists() }.isSuccess }
        compose.onNodeWithContentDescription("Preview").performClick()
        compose.waitForIdle()

        var green = 0
        for (i in 1..20) {
            val shot = instrumentation.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false)
            if (shot != null) {
                green = (0 until shot.height step 10).sumOf { y -> (0 until shot.width step 10).count { x ->
                    shot.getPixel(x, y).let { Color.green(it) > 200 && Color.red(it) < 60 && Color.blue(it) < 60 }
                } }
                if (green > 100) break
            }
            SystemClock.sleep(1000)
        }
        assertTrue("The picture is not on the screen ($green green points)", green > 100)
    }
}
