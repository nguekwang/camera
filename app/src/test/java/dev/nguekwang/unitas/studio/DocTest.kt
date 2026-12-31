package dev.nguekwang.unitas.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.unitas.App
import dev.nguekwang.unitas.ui.Actions
import dev.nguekwang.unitas.ui.PlayerConnection
import dev.nguekwang.unitas.ui.theme.UnitasTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The officina's documents: the store, highlighting, the preview HTML and the screens (build/screens/). */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = App::class)
class DocTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun names() {
        assertTrue(DocStore.valid("note.md"))
        assertTrue(DocStore.valid("メモ 2.md"))
        assertFalse(DocStore.valid("../x.md"))
        assertFalse(DocStore.valid(".git"))
        assertFalse(DocStore.valid("a/b.md"))
        assertTrue(DocStore.defaultName("md").matches(Regex("\\d{8}_\\d{6}\\.md")))
    }

    @Test fun store() {
        val s = DocStore(context)
        assertTrue(s.create("a.md", "# A"))
        assertFalse(s.create("a.md"))
        assertEquals("# A", s.read("a.md"))
        assertTrue(s.write("a.md", "# B"))
        assertEquals("a 2.md", s.duplicate("a.md"))
        assertTrue(s.rename("a 2.md", "c.md"))
        assertEquals(setOf("a.md", "c.md"), s.list().map { it.name }.toSet())
        assertTrue(s.delete("c.md"))
        assertEquals(null, s.read("../../shared_prefs/x.xml"))
    }

    @Test fun languages() {
        assertEquals(DocLang.MARKDOWN, DocLang.of("README.md"))
        assertEquals(DocLang.KOTLIN, DocLang.of("Main.KT"))
        assertEquals(DocLang.SVG, DocLang.of("icon.svg"))
        assertEquals(DocLang.PLAIN, DocLang.of("Makefile"))
    }

    @Test fun highlight() {
        val code = "val s = \"if\" // if\nif (x) return 1"
        val a = Highlight.annotate(code, DocLang.KOTLIN)
        fun styleAt(i: Int) = a.spanStyles.filter { i >= it.start && i < it.end }.map { it.item }
        // "val" and the second "if" are keywords; the "if" in the string and comment are not.
        assertEquals(FontWeight.Bold, styleAt(0).single().fontWeight)
        assertEquals(null, styleAt(code.indexOf("\"if\"") + 1).single().fontWeight)
        assertEquals(null, styleAt(code.indexOf("// if") + 3).single().fontWeight)
        assertEquals(FontWeight.Bold, styleAt(code.indexOf("\nif") + 1).single().fontWeight)
        assertEquals(code, a.text)
    }

    @Test fun markdownHtml() {
        val html = DocHtml.markdown("# T\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n- [x] done\n\n~~no~~")
        assertTrue(html.contains("<h1>T</h1>"))
        assertTrue(html.contains("<table>"))
        assertTrue(html.contains("checkbox"))
        assertTrue(html.contains("<del>no</del>"))
        assertTrue(DocHtml.page("<svg/>", DocLang.SVG).contains("<div class=\"svg\"><svg/></div>"))
    }

    private fun shoot(name: String, content: @Composable (Actions) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            UnitasTheme {
                androidx.compose.material3.Surface(color = dev.nguekwang.unitas.ui.theme.Ground) {
                    val ctx = LocalContext.current
                    val nav = rememberNavController()
                    val scope = rememberCoroutineScope()
                    val actions = remember {
                        Actions((ctx.applicationContext as App).container, PlayerConnection(ctx), nav, ctx, scope, SnackbarHostState())
                    }
                    NavHost(nav, startDestination = "s") { composable("s") { content(actions) } }
                }
            }
        }
        repeat(30) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(100) }
        val view = activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        controller.pause().stop().destroy()
    }

    private val sampleMd = """
        # Trip notes

        Packing list for **Sunday**, see [map](https://example.com).

        - [x] camera
        - [ ] *charger*

        > Leave at 08:00

        ```kotlin
        val total = 3
        ```

        | day | place |
        |-----|-------|
        | 1   | Kyoto |
    """.trimIndent()

    private val sampleKt = """
        package dev.example

        /** Adds two numbers. */
        fun add(a: Int, b: Int): Int {
            val label = "sum" // shown on screen
            return a + b + 0x10
        }
    """.trimIndent()

    @Test fun shots() {
        val s = DocStore(context)
        s.create("trip.md", sampleMd)
        s.create("Add.kt", sampleKt)
        s.create("icon.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><circle cx=\"5\" cy=\"5\" r=\"4\" fill=\"#666666\"/></svg>")
        shoot("doc-list") { DocsPane(it) }
        shoot("doc-markdown") { DocEditorScreen(it, "trip.md") }
        shoot("doc-kotlin") { DocEditorScreen(it, "Add.kt") }
        // The WebView does not draw under Robolectric: the preview pages are written out to be drawn by a browser.
        File("build/screens/doc-preview-md.html").writeText(DocHtml.page(sampleMd, DocLang.MARKDOWN))
        File("build/screens/doc-preview-svg.html").writeText(DocHtml.page(s.read("icon.svg")!!, DocLang.SVG))
    }
}
