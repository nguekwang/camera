package dev.nguekwang.vnitas.studio

import android.graphics.Color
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
