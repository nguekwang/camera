package dev.nguekwang.vnitas.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.OwnClock
import dev.nguekwang.vnitas.ui.temperatio.KeyPages
import dev.nguekwang.vnitas.ui.temperatio.TemperatioScreen
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The two connect buttons on the real temperatio tab. Robolectric has no Android Keystore, so
 * saving a key fails here the way it can on a phone: the reason must show, not close the app.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h2000dp-xhdpi", application = App::class)
class ConnectButtonsTest {
    private val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
    private val clock = OwnClock()
    private val view get() = controller.get().window.decorView

    // idleFor, not idle: the clock must move on for the next frame to be drawn.
    private fun settle() = repeat(15) { Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); clock.frame(); Thread.sleep(30) }

    private fun root(v: View): RootForTest? = v as? RootForTest
        ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }

    private fun nodes(): List<SemanticsNode> = root(view)!!.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)

    private fun named(name: String) = nodes().first { name in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    private fun type(field: String, text: String) {
        named(field).config[SemanticsActions.SetText].action!!(AnnotatedString(text)); settle()
    }

    private fun press(button: String) {
        named(button).config[SemanticsActions.OnClick].action!!(); settle()
    }

    private fun assertOpens(button: String, url: String) {
        press(button)
        val started = shadowOf(controller.get()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(url, started.dataString)
    }

    private fun assertShown(text: String, times: Int = 1) {
        val n = nodes().count { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
        assertEquals("times \"$text\" is shown", times, n)
    }

    @Test fun reasonsShowUnderTheButtons() {
        controller.get().setContent(clock.recomposer) {
            VNITASTheme {
                val context = LocalContext.current
                val nav = rememberNavController()
                val scope = rememberCoroutineScope()
                val actions = remember {
                    Actions((context.applicationContext as App).container, PlayerConnection(context), nav, context, scope, SnackbarHostState())
                }
                NavHost(nav, startDestination = "s") { composable("s") { TemperatioScreen(actions) } }
            }
        }
        settle()
        assertOpens("Open the B2 key page", KeyPages.B2)
        assertOpens("Open the GitHub token page", KeyPages.GITHUB)

        press("Save and test connection")
        press("Save and check the GitHub token")
        assertShown("Enter the keyID, applicationKey and bucket")
        assertShown("Enter the GitHub token in temperatio")

        type("B2 keyID", "key1"); type("B2 applicationKey", "secret"); type("Bucket", "media")
        press("Save and test connection")
        assertShown("Could not save on this device. Retry")
        type("GitHub token", "t0k")
        press("Save and check the GitHub token")
        assertShown("Could not save on this device. Retry", times = 2)

        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screens").apply { mkdirs() }.let { File(it, "connect-not-saved.png") }
            .outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
        clock.stop()
    }
}
