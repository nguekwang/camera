package dev.nguekwang.vnitas.studio

import android.graphics.Color
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = dev.nguekwang.vnitas.App::class)
class StudioLogicTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun floodFillStopsAtLines() {
        val b = ImageOps.blank(10, 10, Color.WHITE)
        for (y in 0 until 10) b.setPixel(5, y, Color.BLACK)
        val changed = ImageOps.floodFill(b, 1, 1, Color.RED)
        assertEquals(50, changed)
        assertEquals(Color.RED, b.getPixel(0, 9))
        assertEquals(Color.BLACK, b.getPixel(5, 3))
        assertEquals(Color.WHITE, b.getPixel(6, 3))
    }

    @Test fun cropRotateFlip() {
        val b = ImageOps.blank(4, 2, Color.WHITE)
        b.setPixel(0, 0, Color.RED)
        val r = ImageOps.rotateRight(b)
        assertEquals(2, r.width)
        assertEquals(4, r.height)
        assertEquals(Color.RED, r.getPixel(1, 0))
        assertEquals(Color.RED, ImageOps.flipHorizontal(b).getPixel(3, 0))
        val c = ImageOps.crop(b, 0, 0, 2, 1)
        assertEquals(2, c.width)
        assertEquals(Color.RED, c.getPixel(0, 0))
    }

    @Test fun flattenHonorsVisibility() {
        val bottom = Layer(ImageOps.blank(2, 2, Color.WHITE))
        val top = Layer(ImageOps.blank(2, 2, Color.BLUE), visible = false)
        assertEquals(Color.WHITE, ImageOps.flatten(2, 2, listOf(bottom, top)).getPixel(0, 0))
        top.visible = true
        assertEquals(Color.BLUE, ImageOps.flatten(2, 2, listOf(bottom, top)).getPixel(0, 0))
    }

    @Test fun colorCodesReadAndWrite() {
        assertEquals(0xFF1E88E5.toInt(), ColorCode.parse("#1E88E5"))
        assertEquals(0xFF1E88E5.toInt(), ColorCode.parse(" 1e88e5 "))
        assertEquals(0x801E88E5.toInt(), ColorCode.parse("#801E88E5"))
        assertNull(ColorCode.parse("#1E88E"))
        assertNull(ColorCode.parse("#GGGGGG"))
        assertNull(ColorCode.parse("-1E88E5"))
        assertEquals("#1E88E5", ColorCode.text(0xFF1E88E5.toInt()))
        assertEquals("#801E88E5", ColorCode.text(0x801E88E5.toInt()))
        assertEquals("#000000", ColorCode.text(Color.BLACK))
    }

    @Test fun squareEndKeepsTheLongerSideAndTheDirection() {
        assertEquals(40f to 40f, ImageOps.squareEnd(10f, 10f, 40f, 20f))
        assertEquals(-20f to 40f, ImageOps.squareEnd(10f, 10f, 0f, 40f))
        assertEquals(-40f to -40f, ImageOps.squareEnd(10f, 10f, -40f, 5f))
    }

    @Test fun nearlySquareShapeBecomesSquare() {
        assertEquals(40f to 40f, ImageOps.shapeEnd(10f, 10f, 40f, 38f))
        assertEquals(-20f to 40f, ImageOps.shapeEnd(10f, 10f, -18f, 40f))
        // Clearly not a square: left where the finger is.
        assertEquals(40f to 20f, ImageOps.shapeEnd(10f, 10f, 40f, 20f))
        assertEquals(10f to 10f, ImageOps.shapeEnd(10f, 10f, 10f, 10f))
    }

    @Test fun aPartIsFoundFramedAndTurned() {
        val b = ImageOps.blank(200, 200)
        android.graphics.Canvas(b).drawRect(20f, 40f, 120f, 60f, android.graphics.Paint().apply { color = Color.RED })
        assertNull(ImageOps.bounds(ImageOps.blank(10, 10)))
        assertEquals(RectF(20f, 40f, 120f, 60f), ImageOps.bounds(b))
        assertTrue(ImageOps.covers(b, 70f, 50f))
        assertTrue(!ImageOps.covers(b, 70f, 70f))
        assertTrue(!ImageOps.covers(b, -1f, 500f))
        // A quarter turn around its middle: as high as it was wide.
        val turned = ImageOps.bounds(ImageOps.transform(b, android.graphics.Matrix().apply { postRotate(90f, 70f, 50f) }))!!
        assertEquals(20f, turned.width(), 2f)
        assertEquals(100f, turned.height(), 2f)
        assertEquals(70f, turned.centerX(), 1f)
    }

    @Test fun aPartSizedPastTheCanvasComesBack() {
        val b = ImageOps.blank(200, 200)
        android.graphics.Canvas(b).drawRect(20f, 40f, 120f, 60f, android.graphics.Paint().apply { color = Color.RED })
        val layer = Layer(b)
        layer.move(android.graphics.Matrix().apply { postScale(10f, 10f, 70f, 50f) })
        // Wider than the canvas now: it reaches both sides.
        assertEquals(200f, ImageOps.bounds(layer.bitmap)!!.width(), 0f)
        layer.move(android.graphics.Matrix().apply { postScale(0.1f, 0.1f, 70f, 50f) })
        assertEquals(RectF(20f, 40f, 120f, 60f), ImageOps.bounds(layer.bitmap)!!.apply { set(Math.round(left).toFloat(), Math.round(top).toFloat(), Math.round(right).toFloat(), Math.round(bottom).toFloat()) })
    }

    @Test fun cropFrameStartsAroundEverything() {
        assertEquals(RectF(0f, 0f, 100f, 200f), CropFrame.whole(100, 200))
    }

    @Test fun cropFrameIsHeldByEdgesCornersAndInside() {
        val r = RectF(100f, 100f, 400f, 500f)
        assertEquals(CropGrip.TOP_LEFT, CropFrame.grip(r, 90f, 110f, 30f))
        assertEquals(CropGrip.BOTTOM_RIGHT, CropFrame.grip(r, 410f, 490f, 30f))
        assertEquals(CropGrip.RIGHT, CropFrame.grip(r, 395f, 300f, 30f))
        assertEquals(CropGrip.TOP, CropFrame.grip(r, 250f, 100f, 30f))
        assertEquals(CropGrip.MOVE, CropFrame.grip(r, 250f, 300f, 30f))
        assertNull(CropFrame.grip(r, 50f, 300f, 30f))
        // A frame smaller than the reach can still be moved by its middle.
        assertEquals(CropGrip.MOVE, CropFrame.grip(RectF(0f, 0f, 30f, 30f), 15f, 15f, 30f))
    }

    @Test fun cropFrameStaysInsideTheCanvas() {
        val r = RectF(100f, 100f, 400f, 500f)
        assertEquals(RectF(150f, 100f, 400f, 450f), CropFrame.drag(r, CropGrip.BOTTOM_LEFT, 50f, -50f, 1000, 1000))
        assertEquals(RectF(0f, 0f, 400f, 500f), CropFrame.drag(r, CropGrip.TOP_LEFT, -900f, -900f, 1000, 1000))
        // Never inside out: an edge stops short of the opposite one.
        assertEquals(RectF(100f, 100f, 100f + CropFrame.MIN, 500f), CropFrame.drag(r, CropGrip.RIGHT, -900f, 0f, 1000, 1000))
        assertEquals(RectF(700f, 0f, 1000f, 400f), CropFrame.drag(r, CropGrip.MOVE, 900f, -900f, 1000, 1000))
    }

    @Test fun nearlySquareCropFrameBecomesSquare() {
        val r = RectF(100f, 100f, 400f, 500f)
        // A corner: the opposite corner stays, the shorter side wins.
        assertEquals(RectF(100f, 100f, 480f, 480f), CropFrame.drag(r, CropGrip.BOTTOM_RIGHT, 100f, -20f, 1000, 1000))
        assertEquals(RectF(20f, 120f, 400f, 500f), CropFrame.drag(r, CropGrip.TOP_LEFT, -100f, 20f, 1000, 1000))
        // An edge: only that edge moves, to the length of the other side.
        assertEquals(RectF(100f, 100f, 500f, 500f), CropFrame.drag(r, CropGrip.RIGHT, 80f, 0f, 1000, 1000))
        assertEquals(RectF(100f, 200f, 400f, 500f), CropFrame.drag(r, CropGrip.TOP, 0f, 120f, 1000, 1000))
        // No room for the square: the edge stays where the finger put it.
        assertEquals(RectF(100f, 100f, 480f, 500f), CropFrame.drag(r, CropGrip.RIGHT, 80f, 0f, 480, 1000))
        for (grip in CropGrip.entries) for (d in listOf(-900f, -37f, 37f, 900f)) {
            val out = CropFrame.drag(r, grip, d, d / 2, 900, 600)
            assertTrue("$grip $d $out", out.left >= 0f && out.top >= 0f && out.right <= 900f && out.bottom <= 600f && out.width() >= CropFrame.MIN && out.height() >= CropFrame.MIN)
        }
    }

    @Test fun textIsDrawnBelowAndRightOfItsCorner() {
        val b = ImageOps.blank(300, 200, Color.WHITE)
        ImageOps.drawText(b, "HI\nHI", 100f, 50f, Color.RED, 40f)
        fun inked(x0: Int, y0: Int, x1: Int, y1: Int) = (x0 until x1).any { x -> (y0 until y1).any { y -> b.getPixel(x, y) != Color.WHITE } }
        assertTrue(inked(100, 50, 300, 100))
        // The second line.
        assertTrue(inked(100, 100, 300, 150))
        assertTrue(!inked(0, 0, 300, 50))
        assertTrue(!inked(0, 0, 100, 200))
        assertEquals(Color.RED, (100 until 300).firstNotNullOf { x -> (50 until 100).firstOrNull { y -> b.getPixel(x, y) == Color.RED }?.let { Color.RED } })
    }

    @Test fun fitKeepsShape() {
        assertEquals(4096 to 2048, ImageOps.fit(8000, 4000))
        assertEquals(100 to 50, ImageOps.fit(100, 50))
    }

    @Test fun toggleAddsAndRemovesNotes() {
        var s = Song.starter()
        s = SongEdit.toggle(s, 1, 3, 60, 4)
        assertEquals(listOf(Note(3, 60, 4)), s.tracks[1].notes)
        // A tap anywhere on the note removes it.
        s = SongEdit.toggle(s, 1, 5, 60, 1)
        assertTrue(s.tracks[1].notes.isEmpty())
    }

    @Test fun barsCutAndRepeat() {
        var s = SongEdit.toggle(Song.starter(), 1, 60, 64, 8)
        assertEquals(4, s.tracks[1].notes[0].length)
        s = SongEdit.bars(s, 1)
        assertEquals(16, s.steps)
        s = SongEdit.toggle(s, 1, 0, 60, 1)
        s = SongEdit.repeat(s)
        assertEquals(2, s.bars)
        assertEquals(listOf(0, 16), s.tracks[1].notes.map { it.step })
    }

    @Test fun synthMakesSoundOfTheRightLength() {
        var s = Song(tempo = 120, bars = 1, tracks = listOf(Track(Instrument.PIANO), Track(Instrument.DRUMS)))
        s = SongEdit.toggle(s, 0, 0, 69, 4)
        s = SongEdit.toggle(s, 1, 4, Drum.KICK.pitch, 1)
        val mono = Synth.render(s, tail = 0.0)
        assertEquals((16 * 0.125 * Synth.RATE).toInt(), mono.size)
        assertTrue(mono.any { kotlin.math.abs(it) > 0.05f })
        assertTrue(mono.all { it in -1f..1f })
        assertEquals(440.0, Synth.frequency(69), 1e-9)
    }

    @Test fun wavHeader() {
        val out = ByteArrayOutputStream()
        Synth.writeWav(ShortArray(8), out)
        val b = out.toByteArray()
        assertEquals(44 + 16, b.size)
        assertEquals("RIFF", String(b, 0, 4))
        assertEquals("WAVE", String(b, 8, 4))
        assertEquals(16, b[40].toInt())
    }

    @Test fun projectsCreateRenameCopyDelete() {
        val store = ProjectStore(context, StudioKind.IMAGE)
        val p = store.create("a")
        ImageDocIo.createBlank(p, 20, 10)
        store.rename(p.meta.id, "b")
        assertEquals("b", store.open(p.meta.id)!!.meta.name)
        val copy = store.duplicate(p.meta.id, "c")!!
        val (w, h, layers) = ImageDocIo.load(copy)!!
        assertEquals(20, w)
        assertEquals(10, h)
        assertEquals(1, layers.size)
        assertTrue(copy.thumb.exists())
        assertEquals(2, store.list().size)
        store.delete(p.meta.id)
        assertNull(store.open(p.meta.id))
        assertNotNull(store.open(copy.meta.id))
    }

    @Test fun movieClipsMoveAndLength() {
        val m = Movie(clips = listOf(Clip("a", image = true, durationMs = 2000), Clip("b", image = false, startMs = 1000, sourceMs = 5000)))
        assertEquals(6000, MovieEdit.totalMs(m))
        assertEquals(listOf("b", "a"), MovieEdit.move(m, 0, 1).clips.map { it.source })
        assertEquals(1, MovieEdit.remove(m, 0).clips.size)
        val json = ProjectStore.json.encodeToString(Movie.serializer(), m)
        assertEquals(m, ProjectStore.json.decodeFromString(Movie.serializer(), json))
    }
}
