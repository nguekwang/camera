package dev.nguekwang.vnitas.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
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
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.OwnClock
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.PlayerConnection
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The image editor worked by touch, on a white 1000 x 1000 picture: text is typed into a box on
 * the picture (no dialog), shapes drawn nearly square become square, and the crop frame is there to be dragged.
 * Pictures of each step go to build/screens/.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = App::class)
class ImageEditorTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
    private val clock = OwnClock()
    private val view get() = controller.get().window.decorView
    private lateinit var project: Project

    // idleFor, not idle: the clock must move on for the next frame to be drawn.
    private fun settle(times: Int = 15) = repeat(times) {
        Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); clock.frame(); Thread.sleep(30)
    }

    private fun root(v: View): RootForTest? = v as? RootForTest
        ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }

    private fun nodes(): List<SemanticsNode> = root(view)!!.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
    private fun named(name: String) = nodes().filter { name in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    private fun fields() = nodes().filter { it.config.getOrNull(SemanticsActions.SetText) != null }
    private fun press(button: String) { named(button).first().config[SemanticsActions.OnClick].action!!(); settle() }

    private fun shot(name: String): Bitmap {
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screens").apply { mkdirs() }.let { File(it, "$name.png") }.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    /** One finger from one point to another, in screen pixels; the same point twice is a tap. */
    private fun drag(x0: Float, y0: Float, x1: Float = x0, y1: Float = y0) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) {
            MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).let { view.dispatchTouchEvent(it); it.recycle() }
            settle(1)
        }
        send(MotionEvent.ACTION_DOWN, x0, y0)
        if (x0 != x1 || y0 != y1) for (i in 1..10) send(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 10, y0 + (y1 - y0) * i / 10)
        send(MotionEvent.ACTION_UP, x1, y1)
        settle()
    }

    /** The picture's frame on the screen: left, top, right, bottom of its white pixels. */
    private fun frame(bmp: Bitmap): IntArray {
        val xs = (0 until bmp.width).filter { x -> (0 until bmp.height step 4).any { y -> bmp.getPixel(x, y) == Color.WHITE } }
        val ys = (0 until bmp.height).filter { y -> (0 until bmp.width step 4).any { x -> bmp.getPixel(x, y) == Color.WHITE } }
        return intArrayOf(xs.first(), ys.first(), xs.last() + 1, ys.last() + 1)
    }

    private fun open() {
        project = ProjectStore(context, StudioKind.IMAGE).create("Sheet")
        ImageDocIo.save(project, 1000, 1000, listOf(Layer(ImageOps.blank(1000, 1000, Color.WHITE))))
        controller.get().setContent(clock.recomposer) {
            VNITASTheme {
                androidx.compose.material3.Surface(color = dev.nguekwang.vnitas.ui.theme.Ground) {
                    val ctx = LocalContext.current
                    val nav = rememberNavController()
                    val scope = rememberCoroutineScope()
                    val actions = remember { Actions((ctx.applicationContext as App).container, PlayerConnection(ctx), nav, ctx, scope, SnackbarHostState()) }
                    NavHost(nav, startDestination = "s") { composable("s") { ImageEditorScreen(actions, project.meta.id) } }
                }
            }
        }
        repeat(20) { settle(); if (named("Crop").isNotEmpty()) return }
    }

    /** What the work holds after the editor saved it, which it does when the picture is written out. */
    private fun saved(): Bitmap {
        // Saving as a picture saves the work first; the folder for the picture itself is not set here.
        press("Save as a picture")
        repeat(20) { settle(); Thread.sleep(50) }
        return ImageDocIo.render(project)!!
    }

    @After fun close() {
        controller.pause().stop().destroy()
        clock.stop()
    }

    @Test fun textIsTypedIntoABoxOnThePicture() {
        open()
        val f = frame(shot("image-start"))
        press("Text")
        assertEquals(0, fields().size)
        // A tap a quarter in from the picture's top left corner.
        drag(f[0] + (f[2] - f[0]) * 0.25f, f[1] + (f[3] - f[1]) * 0.25f)
        assertEquals("one box to type into, on the screen itself", 1, fields().size)
        shot("image-text-box")
        val box = fields().single().boundsInRoot
        assertTrue("the box is on the picture: $box", box.left >= f[0] && box.top >= f[1] && box.right <= f[2] && box.bottom <= f[3])
        fields().single().config[SemanticsActions.SetText].action!!(AnnotatedString("Hello")); settle()
        shot("image-text-typing")
        press("Done")
        assertEquals(0, fields().size)
        shot("image-text-done")

        val out = saved()
        fun inked(x0: Int, y0: Int, x1: Int, y1: Int) = (x0 until x1 step 2).any { x -> (y0 until y1 step 2).any { y -> out.getPixel(x, y) != Color.WHITE } }
        // Drawn from the tapped point to the right and down, nowhere else.
        assertTrue(inked(245, 245, 500, 320))
        assertTrue(!inked(0, 0, 1000, 240))
        assertTrue(!inked(0, 0, 240, 1000))
        assertTrue(!inked(0, 400, 1000, 1000))
    }

    /** The color dialog takes a typed code, and shows the code of what the sliders mix. */
    @Test fun colorCodeIsTyped() {
        var picked = 0
        controller.get().setContent(clock.recomposer) { VNITASTheme { ColorDialog(Color.BLACK, onDismiss = {}) { picked = it } } }
        settle()
        val window = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
        fun all() = root(window)!!.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
        fun field() = all().single { it.config.getOrNull(SemanticsActions.SetText) != null }
        assertEquals("#000000", field().config[SemanticsProperties.EditableText].text)
        field().config[SemanticsActions.SetText].action!!(AnnotatedString("#1E88E5")); settle()
        val bmp = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
        window.draw(Canvas(bmp))
        File("build/screens").apply { mkdirs() }.let { File(it, "image-color-code.png") }.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        all().first { "OK" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.config[SemanticsActions.OnClick].action!!(); settle()
        assertEquals("the color to the digit", 0xFF1E88E5.toInt(), picked)
    }

    @Test fun cancelLeavesThePictureAsItWas() {
        open()
        val f = frame(shot("image-start"))
        press("Text")
        drag(f[0] + 100f, f[1] + 100f)
        fields().single().config[SemanticsActions.SetText].action!!(AnnotatedString("Gone")); settle()
        press("Cancel")
        assertEquals(0, fields().size)
        val out = saved()
        assertTrue((0 until 1000 step 5).all { x -> (0 until 1000 step 5).all { y -> out.getPixel(x, y) == Color.WHITE } })
    }

    @Test fun nearlySquareRectangleIsASquare() {
        open()
        val f = frame(shot("image-start"))
        val side = (f[2] - f[0]).toFloat()
        press("Rectangle")
        // No button for it: it is there from the drag alone.
        assertEquals(0, named("Square or circle").size)
        // Almost as far down as across: 60% across, 56% down.
        drag(f[0] + side * 0.2f, f[1] + side * 0.2f, f[0] + side * 0.8f, f[1] + side * 0.76f)
        shot("image-square")
        val out = saved()
        val xs = (0 until 1000).filter { x -> (0 until 1000).any { y -> out.getPixel(x, y) != Color.WHITE } }
        val ys = (0 until 1000).filter { y -> (0 until 1000).any { x -> out.getPixel(x, y) != Color.WHITE } }
        val w = xs.last() - xs.first()
        val h = ys.last() - ys.first()
        assertTrue("as wide as it is high: $w x $h", kotlin.math.abs(w - h) <= 2 && w in 560..640)
    }

    @Test fun backFromEditingChoosesAndAPartIsMoved() {
        open()
        val f = frame(shot("image-start"))
        val side = (f[2] - f[0]).toFloat()
        // It opens choosing: nothing to draw with yet.
        assertEquals(0, named("Size").size)
        assertEquals(0, named("Move layer").size)
        press("Rectangle")
        assertEquals(1, named("Size").size)
        press("Filled shapes")
        // 20% to 40% across, 20% to 50% down.
        drag(f[0] + side * 0.2f, f[1] + side * 0.2f, f[0] + side * 0.4f, f[1] + side * 0.5f)
        controller.get().onBackPressedDispatcher.onBackPressed(); settle()
        assertEquals("back from editing is choosing, still in the editor", 0, named("Size").size)
        assertEquals(1, named("Crop").size)
        shot("image-choose")
        // The rectangle alone, taken by its middle and moved 40% to the right.
        drag(f[0] + side * 0.3f, f[1] + side * 0.35f, f[0] + side * 0.7f, f[1] + side * 0.35f)
        shot("image-choose-moved")
        val out = saved()
        val xs = (0 until 1000).filter { x -> (0 until 1000).any { y -> out.getPixel(x, y) != Color.WHITE } }
        val ys = (0 until 1000).filter { y -> (0 until 1000).any { x -> out.getPixel(x, y) != Color.WHITE } }
        assertEquals(600.0, xs.first().toDouble(), 12.0)
        assertEquals(800.0, xs.last().toDouble(), 12.0)
        assertEquals(200.0, ys.first().toDouble(), 12.0)
        assertEquals(500.0, ys.last().toDouble(), 12.0)
    }

    @Test fun cropFrameIsThereAndIsDragged() {
        open()
        val f = frame(shot("image-start"))
        val side = (f[2] - f[0]).toFloat()
        press("Crop")
        // Nothing to confirm until the frame is moved.
        assertEquals(0, named("Done").size)
        shot("image-crop-start")
        // The bottom right corner, pulled in by 40% across and 20% up.
        drag(f[2] - 4f, f[3] - 4f, f[2] - 4f - side * 0.4f, f[3] - 4f - side * 0.2f)
        assertEquals(1, named("Done").size)
        shot("image-crop-dragged")
        press("Done")
        assertEquals(0, named("Done").size)
        shot("image-crop-done")
        val out = saved()
        assertEquals(600.0, out.width.toDouble(), 6.0)
        assertEquals(800.0, out.height.toDouble(), 6.0)
    }
}
