package dev.nguekwang.vnitas.studio

import kotlinx.serialization.Serializable
import java.io.DataOutputStream
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * A song for the DTM: tracks of notes on a grid of sixteenth notes ("steps", 16 to a bar).
 * Melodic tracks use MIDI note numbers (60 = middle C); the drum track uses [Drum] numbers.
 */
@Serializable
data class Song(
    val tempo: Int = 120,
    val bars: Int = 4,
    val tracks: List<Track> = emptyList(),
) {
    val steps: Int get() = bars * STEPS_PER_BAR

    companion object {
        const val STEPS_PER_BAR = 16
        const val MIN_TEMPO = 40
        const val MAX_TEMPO = 240
        const val MAX_BARS = 64

        /** A new song: a drum track and a lead, both empty. */
        fun starter() = Song(
            tracks = listOf(
                Track(Instrument.DRUMS),
                Track(Instrument.PIANO),
            ),
        )
    }
}

@Serializable
data class Track(
    val instrument: Instrument,
    val volume: Float = 0.8f,
    val muted: Boolean = false,
    val notes: List<Note> = emptyList(),
)

@Serializable
data class Note(val step: Int, val pitch: Int, val length: Int = 1)

enum class Instrument { PIANO, SQUARE, SAW, SINE, BASS, PAD, PLUCK, DRUMS }

/** The drum sounds, by the General MIDI numbers they stand for. */
enum class Drum(val pitch: Int) { KICK(36), SNARE(38), CLAP(39), CLOSED_HAT(42), OPEN_HAT(46), TOM(45) }

/** Edits that return a new song; the editor keeps the old ones for undo. */
object SongEdit {
    /** Adds a note at ([step], [pitch]), or removes the note that covers that cell. */
    fun toggle(song: Song, track: Int, step: Int, pitch: Int, length: Int): Song {
        val t = song.tracks.getOrNull(track) ?: return song
        val hit = t.notes.firstOrNull { it.pitch == pitch && step >= it.step && step < it.step + it.length }
        val notes = if (hit != null) t.notes - hit else {
            val len = length.coerceIn(1, song.steps - step)
            t.notes + Note(step, pitch, len)
        }
        return replace(song, track, t.copy(notes = notes.sortedWith(compareBy({ it.step }, { it.pitch }))))
    }

    /** The note that covers ([step], [pitch]), or a new one starting there, is made to end at step [to]. */
    fun stretch(song: Song, track: Int, step: Int, pitch: Int, to: Int): Song {
        val t = song.tracks.getOrNull(track) ?: return song
        val hit = t.notes.firstOrNull { it.pitch == pitch && step >= it.step && step < it.step + it.length }
        val start = hit?.step ?: step
        val note = Note(start, pitch, (to - start + 1).coerceIn(1, song.steps - start))
        val notes = if (hit != null) t.notes - hit + note else t.notes + note
        return replace(song, track, t.copy(notes = notes.sortedWith(compareBy({ it.step }, { it.pitch }))))
    }

    fun replace(song: Song, index: Int, track: Track): Song =
        song.copy(tracks = song.tracks.toMutableList().also { it[index] = track })

    /** Changes the length; notes past the end are cut. */
    fun bars(song: Song, bars: Int): Song {
        val b = bars.coerceIn(1, Song.MAX_BARS)
        val steps = b * Song.STEPS_PER_BAR
        return song.copy(
            bars = b,
            tracks = song.tracks.map { t ->
                t.copy(notes = t.notes.filter { it.step < steps }.map { it.copy(length = it.length.coerceAtMost(steps - it.step)) })
            },
        )
    }

    /** Copies the first [bars] bars after themselves, doubling the song (up to [Song.MAX_BARS]). */
    fun repeat(song: Song): Song {
        val doubled = (song.bars * 2).coerceAtMost(Song.MAX_BARS)
        if (doubled == song.bars) return song
        val shift = song.steps
        val longer = bars(song, doubled)
        return longer.copy(tracks = longer.tracks.map { t ->
            t.copy(notes = t.notes + t.notes.mapNotNull { n -> if (n.step + shift < longer.steps) n.copy(step = n.step + shift) else null })
        })
    }
}

/**
 * Turns a song into sound: 44.1 kHz, stereo, 16-bit. Each note is an oscillator with an envelope
 * (attack, decay, sustain, release); drums are made from noise and falling sine waves.
 * Everything is mixed, then softly limited so loud parts do not crack.
 */
object Synth {
    const val RATE = 44_100

    fun stepSeconds(tempo: Int): Double = 60.0 / tempo / 4

    fun frequency(pitch: Int): Double = 440.0 * 2.0.pow((pitch - 69) / 12.0)

    /** Mono samples in -1..1 for the whole song plus a short tail for release. */
    fun render(song: Song, tail: Double = 1.0): FloatArray {
        val step = stepSeconds(song.tempo)
        val total = ((song.steps * step + tail) * RATE).toInt()
        val mix = FloatArray(total)
        for (t in song.tracks) {
            if (t.muted) continue
            for (n in t.notes) {
                val start = (n.step * step * RATE).toInt()
                val held = n.length * step
                if (t.instrument == Instrument.DRUMS) drum(mix, start, n.pitch, t.volume)
                else note(mix, start, held, n.pitch, t.instrument, t.volume)
            }
        }
        for (i in mix.indices) mix[i] = tanh(mix[i] * 0.8f)
        return mix
    }

    private class Env(val attack: Double, val decay: Double, val sustain: Double, val release: Double)

    private fun envelope(i: Instrument) = when (i) {
        Instrument.PIANO -> Env(0.005, 0.6, 0.25, 0.3)
        Instrument.SQUARE -> Env(0.01, 0.1, 0.7, 0.1)
        Instrument.SAW -> Env(0.01, 0.2, 0.6, 0.15)
        Instrument.SINE -> Env(0.02, 0.1, 0.8, 0.2)
        Instrument.BASS -> Env(0.005, 0.25, 0.6, 0.08)
        Instrument.PAD -> Env(0.4, 0.5, 0.8, 0.8)
        Instrument.PLUCK -> Env(0.002, 0.25, 0.0, 0.1)
        Instrument.DRUMS -> Env(0.0, 0.0, 0.0, 0.0)
    }

    private fun level(e: Env, t: Double, held: Double): Double {
        val on = when {
            t < e.attack -> t / e.attack
            t < e.attack + e.decay -> 1 - (1 - e.sustain) * (t - e.attack) / e.decay
            else -> e.sustain
        }
        if (t < held) return on
        // Released: fade from where the note was when the key let go.
        val atRelease = when {
            held < e.attack -> held / e.attack
            held < e.attack + e.decay -> 1 - (1 - e.sustain) * (held - e.attack) / e.decay
            else -> e.sustain
        }
        val r = (t - held) / e.release
        return if (r >= 1) 0.0 else atRelease * (1 - r)
    }

    private fun note(mix: FloatArray, start: Int, held: Double, pitch: Int, inst: Instrument, volume: Float) {
        val e = envelope(inst)
        val f = frequency(pitch)
        val length = ((held + e.release) * RATE).toInt()
        var phase = 0.0
        var phase2 = 0.0
        var low = 0.0
        val gain = 0.25 * volume
        for (k in 0 until length) {
            val i = start + k
            if (i >= mix.size) break
            val t = k.toDouble() / RATE
            val env = level(e, t, held)
            phase = (phase + f / RATE) % 1.0
            phase2 = (phase2 + f * 1.006 / RATE) % 1.0
            val s = when (inst) {
                Instrument.PIANO -> {
                    val d = exp(-t * 3)
                    sin(2 * PI * phase) + 0.5 * d * sin(4 * PI * phase) + 0.25 * d * sin(6 * PI * phase)
                }
                Instrument.SQUARE -> if (phase < 0.5) 0.6 else -0.6
                Instrument.SAW -> (2 * phase - 1) * 0.7
                Instrument.SINE -> sin(2 * PI * phase)
                Instrument.BASS -> {
                    // A saw, darkened by a simple low-pass filter.
                    low += (2 * phase - 1 - low) * 0.08
                    low * 1.6
                }
                Instrument.PAD -> ((2 * phase - 1) + (2 * phase2 - 1)) * 0.35
                Instrument.PLUCK -> sin(2 * PI * phase) * exp(-t * 8) + 0.3 * (if (phase < 0.5) 1 else -1) * exp(-t * 20)
                Instrument.DRUMS -> 0.0
            }
            mix[i] += (s * env * gain).toFloat()
        }
    }

    private var seed = 1L
    private fun noise(): Double {
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        return ((seed ushr 33).toDouble() / (1L shl 31).toDouble()) - 1.0
    }

    private fun drum(mix: FloatArray, start: Int, pitch: Int, volume: Float) {
        seed = pitch.toLong() * 7919L + 1
        val gain = 0.5 * volume
        val (length, sound) = when (pitch) {
            Drum.KICK.pitch -> 0.35 to { t: Double -> sin(2 * PI * (50 * t + 90 * (1 - exp(-t * 30)) / 30)) * exp(-t * 9) }
            Drum.SNARE.pitch -> 0.2 to { t: Double -> (0.6 * noise() + 0.4 * sin(2 * PI * 190 * t)) * exp(-t * 18) }
            Drum.CLAP.pitch -> 0.25 to { t: Double ->
                val burst = if (t < 0.03) abs(sin(t * 2 * PI * 100)) else 1.0
                noise() * burst * exp(-t * 14) * 0.8
            }
            Drum.CLOSED_HAT.pitch -> 0.06 to { t: Double -> highNoise() * exp(-t * 60) * 0.5 }
            Drum.OPEN_HAT.pitch -> 0.3 to { t: Double -> highNoise() * exp(-t * 10) * 0.4 }
            Drum.TOM.pitch -> 0.3 to { t: Double -> sin(2 * PI * (110 * t + 60 * (1 - exp(-t * 15)) / 15)) * exp(-t * 10) }
            else -> 0.1 to { t: Double -> noise() * exp(-t * 30) }
        }
        val n = (length * RATE).toInt()
        for (k in 0 until n) {
            val i = start + k
            if (i >= mix.size) break
            mix[i] += (sound(k.toDouble() / RATE) * gain).toFloat()
        }
    }

    private var lastNoise = 0.0
    /** Noise with the low end taken out, for cymbals. */
    private fun highNoise(): Double {
        val n = noise()
        val out = n - lastNoise
        lastNoise = n
        return out * 0.7
    }

    /** 16-bit stereo samples (left and right the same). */
    fun toPcm16(mono: FloatArray): ShortArray {
        val out = ShortArray(mono.size * 2)
        for (i in mono.indices) {
            val v = (mono[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
            out[2 * i] = v
            out[2 * i + 1] = v
        }
        return out
    }

    /** Writes a WAV file (PCM, 16-bit, stereo). */
    fun writeWav(pcm: ShortArray, out: OutputStream) {
        val data = pcm.size * 2
        val d = DataOutputStream(out.buffered())
        fun le32(v: Int) { d.write(v and 0xFF); d.write(v shr 8 and 0xFF); d.write(v shr 16 and 0xFF); d.write(v shr 24 and 0xFF) }
        fun le16(v: Int) { d.write(v and 0xFF); d.write(v shr 8 and 0xFF) }
        d.writeBytes("RIFF"); le32(36 + data); d.writeBytes("WAVE")
        d.writeBytes("fmt "); le32(16); le16(1); le16(2); le32(RATE); le32(RATE * 4); le16(4); le16(16)
        d.writeBytes("data"); le32(data)
        val buf = ByteArray(8192)
        var i = 0
        while (i < pcm.size) {
            var b = 0
            while (b < buf.size && i < pcm.size) {
                val s = pcm[i++].toInt()
                buf[b++] = (s and 0xFF).toByte()
                buf[b++] = (s shr 8 and 0xFF).toByte()
            }
            d.write(buf, 0, b)
        }
        d.flush()
    }
}

object SongIo {
    fun load(project: Project): Song? = runCatching {
        ProjectStore.json.decodeFromString<Song>(project.json.readText())
    }.getOrNull()

    fun save(project: Project, song: Song) {
        project.json.writeText(ProjectStore.json.encodeToString(Song.serializer(), song))
    }

    /** Renders the song to a WAV file (used by movies). */
    fun renderTo(song: Song, file: java.io.File) {
        file.outputStream().use { Synth.writeWav(Synth.toPcm16(Synth.render(song)), it) }
    }
}
