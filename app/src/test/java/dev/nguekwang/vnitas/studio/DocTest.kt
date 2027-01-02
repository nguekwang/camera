package dev.nguekwang.vnitas.studio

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
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.PlayerConnection
import dev.nguekwang.vnitas.ui.files.FilePickerDialog
import dev.nguekwang.vnitas.ui.files.Place
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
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

    @Test fun highlightColors() {
        val code = "val s = \"if\" // if\nif (x) return 1"
        val a = Highlight.annotate(code, DocLang.KOTLIN)
        fun color(t: androidx.compose.ui.text.AnnotatedString, i: Int) = t.spanStyles.filter { i >= it.start && i < it.end }.map { it.item.color }.lastOrNull()
        val kinds = listOf("val", "\"if\"", "// if", "1").map { color(a, code.indexOf(it)) }
        assertEquals(4, kinds.filterNotNull().toSet().size)
        // A code block in Markdown that names its language looks as the file would.
        val md = Highlight.annotate("# T\n```kotlin\n$code\n```\nval", DocLang.MARKDOWN)
        assertEquals(kinds, listOf("val", "\"if\"", "// if", "1").map { color(md, md.text.indexOf(it)) })
        assertEquals(null, color(md, md.text.lastIndexOf("val")))
    }

    private val link = DocLink("me/notes", "docs/trip/a.md", "main")

    @Test fun mediaAddresses() {
        val name = "a (1)_\u5199\u771f 100%.jpg"
        val b2 = MediaAddress.of(Place.Remote("p/"), "p/$name", null)
        assertEquals("remote://p/a%20%281%29%5F\u5199\u771f%20100%25.jpg", b2)
        assertEquals("p/$name", android.net.Uri.decode(b2.removePrefix("remote://")))
        assertEquals("local:///storage/emulated/0/x.mp4", MediaAddress.of(Place.Local(), "/storage/emulated/0/x.mp4", link))
        val git = Place.Git("me/notes", "main", "img")
        assertEquals("../../img/x.png", MediaAddress.of(git, "img/x.png", link))
        assertEquals("x.png", MediaAddress.of(git, "docs/trip/x.png", link))
        assertEquals("git://me/other/img/x.png", MediaAddress.of(git.copy(repo = "me/other"), "img/x.png", link))
        // What is written is found again.
        assertEquals("git://me/notes/img/x.png", MediaAddress.absolute("../../img/x.png", link))
        assertEquals("git://me/notes/img/x.png", MediaAddress.absolute("/img/x.png", link))
        assertEquals(null, MediaAddress.absolute("../../../x.png", link))
        assertEquals(null, MediaAddress.absolute("https://example.com/x.png", link))
        assertEquals(null, MediaAddress.absolute("x.png", null))
        assertEquals(null, MediaAddress.absolute("remote://a/secret.txt", null))
    }

    @Test fun mediaInPreview() {
        fun page(s: String, lang: DocLang = DocLang.MARKDOWN) = DocHtml.media(DocHtml.page(s, lang)) { MediaAddress.absolute(it, link) }
        for (kind in listOf("jpg", "mp4")) for (lang in listOf(DocLang.MARKDOWN, DocLang.HTML)) {
            val address = MediaAddress.of(Place.Remote(), "p/a [1] & \"b\".$kind", null)
            val html = page(MediaAddress.snippet(lang, address, "a [1] & \"b\""), lang)
            val urls = Regex("\"(https://media.invalid/[^\"]*)\"").findAll(html).map { android.net.Uri.parse(it.groupValues[1]) }.toList()
            assertEquals(html, 2, urls.size)
            assertEquals(address, DocHtml.addressOf(urls[0], open = true))
            assertEquals(address, DocHtml.addressOf(urls[1], open = false))
            assertEquals(null, DocHtml.addressOf(urls[1], open = true))
            assertEquals(kind == "mp4", html.contains("<path"))
        }
        // Code that shows the mark, and pictures of the web, stay as they are.
        assertFalse(page("`<img src=\"remote://a.jpg\">` ![x](https://example.com/a.jpg)").contains("media.invalid"))
        val long = "<video src=\"remote://a.mp4\">" + "x ".repeat(100_000)
        assertTrue(DocHtml.media(long) { it }.contains("media.invalid/picture"))
    }

    @Test fun placesGoUp() {
        val sd = listOf("/s/0", "/s/card")
        assertEquals(Place.Remote("a/"), Place.Remote("a/b/").parent())
        assertEquals(Place.Top, Place.Remote().parent())
        assertEquals(Place.Local(), Place.Local("/s/0").parent(sd))
        assertEquals(Place.Top, Place.Local("/s/0").parent(sd.take(1)))
        assertEquals(Place.Local("/s/0"), Place.Local("/s/0/DCIM").parent(sd))
        assertEquals(Place.Git("o/r", "main"), Place.Git("o/r", "main", "a").parent())
        assertEquals(Place.Git(), Place.Git("o/r", "main").parent())
    }

    /** A picture of this phone: found by its address, drawn for the preview, and never another kind of file. */
    @Test fun localPicture() {
        val dir = File(context.cacheDir, "pics").apply { mkdirs() }
        val pic = File(dir, "a b.png")
        pic.outputStream().use { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val media = DocMedia(context, (context.applicationContext as App).container, null)
        val address = MediaAddress.of(Place.Local(), pic.absolutePath, null)
        assertEquals(pic.absolutePath, kotlinx.coroutines.runBlocking { media.file(address) }?.path)
        assertEquals("image/png", media.picture(address)?.mimeType)
        assertEquals(null, media.picture("remote://" + pic.absolutePath))
        assertEquals(null, media.picture("local:///gone.png"))
    }

    @Test fun markdownHtml() {
        val html = DocHtml.markdown("# T\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n- [x] done\n\n~~no~~")
        assertTrue(html.contains("<h1>T</h1>"))
        assertTrue(html.contains("<table>"))
        assertTrue(html.contains("checkbox"))
        assertTrue(html.contains("<del>no</del>"))
        assertTrue(DocHtml.page("<svg/>", DocLang.SVG).contains("<div class=\"svg\"><svg/></div>"))
    }

    /** Every window is drawn, so that a dialog shows too. */
    private fun shoot(name: String, content: @Composable (Actions) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            VNITASTheme {
                androidx.compose.material3.Surface(color = dev.nguekwang.vnitas.ui.theme.Ground) {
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
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let {
            it.draw(Canvas(bmp).apply { translate((view.width - it.width) / 2f, (view.height - it.height) / 2f) })
        }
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
        dev.nguekwang.vnitas.data.local.StorageAccess.grantedForTest = true
        val dir = File(context.cacheDir, "pick").apply { File(this, "Camera").mkdirs() }
        File(dir, "photo.png").outputStream().use { Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF9FC5E8.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(dir, "clip.mp4").writeText("x")
        File(dir, "notes.pdf").writeText("x")
        shoot("doc-pick-top") { FilePickerDialog(it, Place.Top, MediaAddress.KINDS, {}, {}) { _, _ -> } }
        shoot("doc-pick-local") { FilePickerDialog(it, Place.Local(dir.absolutePath), MediaAddress.KINDS, {}, {}) { _, _ -> } }
        dev.nguekwang.vnitas.data.local.StorageAccess.grantedForTest = null
        // The WebView does not draw under Robolectric: the preview pages are written out to be drawn by a browser.
        File("build/screens/doc-preview-md.html").writeText(DocHtml.page(sampleMd, DocLang.MARKDOWN))
        File("build/screens/doc-preview-svg.html").writeText(DocHtml.page(s.read("icon.svg")!!, DocLang.SVG))
    }
}
