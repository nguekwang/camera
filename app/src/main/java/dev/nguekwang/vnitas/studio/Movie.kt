package dev.nguekwang.vnitas.studio

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import kotlinx.serialization.Serializable
import java.io.File

/**
 * A movie (MV): clips (videos and pictures) one after another, each with an optional caption,
 * and one piece of music under the whole movie (it repeats if shorter than the movie).
 */
@Serializable
data class Movie(
    val width: Int = 1080,
    val height: Int = 1920,
    val clips: List<Clip> = emptyList(),
    val music: MusicBed? = null,
)

/**
 * One clip. [source] is a content:// address of a file the user picked, or the name of a file in
 * the movie's own folder (pictures and songs made in the studio are copied there).
 * Video clips play from [startMs] to [endMs] (0 = to the end); pictures show for [durationMs].
 */
@Serializable
data class Clip(
    val source: String,
    val image: Boolean,
    val startMs: Long = 0,
    val endMs: Long = 0,
    val durationMs: Long = 3000,
    val sourceMs: Long = 0,
    val text: String = "",
    val muted: Boolean = false,
) {
    /** How long the clip lasts in the movie. */
    val lengthMs: Long get() = if (image) durationMs else ((if (endMs > 0) endMs else sourceMs) - startMs).coerceAtLeast(0)
}

@Serializable
data class MusicBed(val source: String, val volume: Float = 1f)

object MovieEdit {
    fun move(movie: Movie, from: Int, to: Int): Movie {
        if (from !in movie.clips.indices || to !in movie.clips.indices) return movie
        val list = movie.clips.toMutableList()
        list.add(to, list.removeAt(from))
        return movie.copy(clips = list)
    }

    fun replace(movie: Movie, index: Int, clip: Clip): Movie =
        movie.copy(clips = movie.clips.toMutableList().also { it[index] = clip })

    fun remove(movie: Movie, index: Int): Movie = movie.copy(clips = movie.clips.filterIndexed { i, _ -> i != index })

    fun totalMs(movie: Movie): Long = movie.clips.sumOf { it.lengthMs }
}

@UnstableApi
object MovieIo {
    fun load(project: Project): Movie? = runCatching {
        ProjectStore.json.decodeFromString<Movie>(project.json.readText())
    }.getOrNull()

    fun save(project: Project, movie: Movie) {
        project.json.writeText(ProjectStore.json.encodeToString(Movie.serializer(), movie))
        // Files of the folder no longer used by any clip or the music.
        val used = (movie.clips.map { it.source } + listOfNotNull(movie.music?.source)).toSet()
        project.dir.listFiles().orEmpty()
            .filter { it.name.startsWith(OWN) && it.name !in used }
            .forEach { it.delete() }
    }

    /** The address Media3 and Android read a clip from. */
    fun uri(project: Project, source: String): Uri =
        if (source.contains("://")) Uri.parse(source) else Uri.fromFile(File(project.dir, source))

    /** A new file name in the movie's folder. */
    fun ownName(extension: String) = "$OWN${System.nanoTime()}.$extension"

    private const val OWN = "own_"

    /** The length of a video or sound in milliseconds (0 if unknown). */
    fun videoLengthMs(context: Context, uri: Uri): Long = runCatching {
        retrieve(context, uri) { r -> r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L }
    }.getOrDefault(0L)

    /** MediaMetadataRetriever is closable only from Android 10: release it by hand. */
    private fun <T> retrieve(context: Context, uri: Uri, block: (MediaMetadataRetriever) -> T): T {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            return block(r)
        } finally {
            r.release()
        }
    }

    /** A frame of the clip for the list and the timeline. */
    fun frame(context: Context, project: Project, clip: Clip, maxSide: Int = 320): Bitmap? = runCatching {
        val uri = uri(project, clip.source)
        val full = if (clip.image) {
            ImageOps.load(context, uri)
        } else {
            retrieve(context, uri) { r -> r.getFrameAtTime(clip.startMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }
        } ?: return null
        val scale = minOf(1f, maxSide.toFloat() / maxOf(full.width, full.height))
        Bitmap.createScaledBitmap(full, (full.width * scale).toInt().coerceAtLeast(1), (full.height * scale).toInt().coerceAtLeast(1), true)
    }.getOrNull()

    /**
     * The whole movie as a Media3 composition, for the preview and for export. Blocks: the preview
     * needs the length of every video and of the music, and ends the app without it.
     */
    fun composition(context: Context, project: Project, movie: Movie): Composition? {
        if (movie.clips.isEmpty()) return null
        val frame = Presentation.createForWidthAndHeight(movie.width, movie.height, Presentation.LAYOUT_SCALE_TO_FIT)
        val items = movie.clips.map { clip ->
            val uri = uri(project, clip.source)
            val media = MediaItem.Builder().setUri(uri)
            if (clip.image) {
                media.setImageDurationMs(clip.durationMs)
            } else {
                media.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.startMs)
                        .apply { if (clip.endMs > 0) setEndPositionMs(clip.endMs) }
                        .build()
                )
            }
            val video = mutableListOf<Effect>(frame)
            if (clip.text.isNotBlank()) video += OverlayEffect(listOf(caption(clip.text, movie.width)))
            val lengthMs = if (clip.image) 0 else clip.sourceMs.takeIf { it > 0 } ?: videoLengthMs(context, uri)
            EditedMediaItem.Builder(media.build())
                .apply { if (lengthMs > 0) setDurationUs(lengthMs * 1000) }
                .setRemoveAudio(clip.muted)
                .apply { if (clip.image) setFrameRate(30) }
                .setEffects(Effects(emptyList(), video))
                .build()
        }
        val clips = EditedMediaItemSequence.Builder(items)
            // Pictures and muted clips are silent: keep an audio track so the music and the
            // clips' own sound line up.
            .experimentalSetForceAudioTrack(true)
            .build()
        val sequences = mutableListOf(clips)
        movie.music?.let { bed ->
            val audio: List<AudioProcessor> = if (bed.volume < 0.999f) {
                listOf(ChannelMixingAudioProcessor().apply {
                    for (channels in 1..2) {
                        putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(channels, channels).scaleBy(bed.volume))
                    }
                })
            } else emptyList()
            val musicUri = uri(project, bed.source)
            val musicMs = videoLengthMs(context, musicUri)
            val music = EditedMediaItem.Builder(MediaItem.fromUri(musicUri))
                .apply { if (musicMs > 0) setDurationUs(musicMs * 1000) }
                .setRemoveVideo(true)
                .setEffects(Effects(audio, emptyList()))
                .build()
            sequences += EditedMediaItemSequence.Builder(listOf(music)).setIsLooping(true).build()
        }
        return Composition.Builder(sequences).build()
    }

    /** A caption near the bottom: light gray (#F3F3F3, never pure white) letters on a dark band, sized to the frame. */
    private fun caption(text: String, width: Int): TextOverlay {
        val s = SpannableString(text)
        val all = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        s.setSpan(ForegroundColorSpan(0xFFF3F3F3.toInt()), 0, text.length, all)
        // Solid ground behind the words: nothing is see-through (AGENTS.md).
        s.setSpan(BackgroundColorSpan(0xFF333333.toInt()), 0, text.length, all)
        s.setSpan(AbsoluteSizeSpan((width / 18).coerceAtLeast(24)), 0, text.length, all)
        return TextOverlay.createStaticTextOverlay(
            s,
            StaticOverlaySettings.Builder().setBackgroundFrameAnchor(0f, -0.8f).build(),
        )
    }
}
