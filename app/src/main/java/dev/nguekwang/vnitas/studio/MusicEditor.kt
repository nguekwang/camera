package dev.nguekwang.vnitas.studio

import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import dev.nguekwang.vnitas.ui.common.PlayIcon
import dev.nguekwang.vnitas.ui.common.EditorBar
import dev.nguekwang.vnitas.ui.common.ExportButton
import dev.nguekwang.vnitas.ui.common.ToggleSymbol
import dev.nguekwang.vnitas.ui.common.ShownIconButton
import android.graphics.Bitmap
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.nguekwang.vnitas.playback.WorkPlayer
import dev.nguekwang.vnitas.playback.rememberWorkPlayer
import dev.nguekwang.vnitas.ui.video.AppPlayer
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Square
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.nguekwang.vnitas.ui.common.AppSlider
import dev.nguekwang.vnitas.ui.common.Clearance
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.DialogTitle
import dev.nguekwang.vnitas.ui.theme.DarkGray
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun Instrument.icon(): ImageVector = when (this) {
    Instrument.PIANO -> Icons.Filled.Piano
    Instrument.SQUARE -> Icons.Filled.Square
    Instrument.SAW -> Icons.Filled.ShowChart
    Instrument.SINE -> Icons.Filled.Waves
    Instrument.BASS -> Icons.Filled.GraphicEq
    Instrument.PAD -> Icons.Filled.Cloud
    Instrument.PLUCK -> Icons.Filled.MusicNote
    Instrument.DRUMS -> Icons.Filled.TripOrigin
}

/** Plays the song of [project] over and over until stopped, with the app's one player. */
@UnstableApi
class SongPlayer(context: Context, private val project: Project) : WorkPlayer {
    override val player: ExoPlayer = AppPlayer.build(context).apply { repeatMode = Player.REPEAT_MODE_ONE }

    /** The work's own folder: another song may still play from its own. */
    private val dir = File(context.cacheDir, "song/${project.meta.id}").apply { deleteRecursively() }

    /** Not the editor's: an edit made just before leaving is still heard. */
    private val scope = MainScope()
    private var rendering: Job? = null

    /** From play until stop or pause, also while the song is being rendered. */
    var playing by mutableStateOf(false)
        private set

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { playing = playWhenReady }
            override fun onPlayerError(error: PlaybackException) = stop()
        })
    }

    /** Renders [song] and plays it from the start, in place of what plays. */
    fun play(song: Song) {
        playing = true
        rendering?.cancel()
        rendering = scope.launch {
            val sound = withContext(Dispatchers.Default) { render(song) }
            if (playing) start(sound)
        }
    }

    /** [song] was edited. */
    fun update(song: Song) {
        // Paused from the notification: what it would resume is no longer this song.
        if (playing) play(song) else stop()
    }

    /** Writes [song] as a sound file the player can read. Blocks. */
    private fun render(song: Song): File {
        dir.mkdirs()
        return File.createTempFile("song", ".wav", dir).also { f ->
            f.outputStream().use { Synth.writeWav(Synth.toPcm16(Synth.render(song, tail = 0.0)), it) }
        }
    }

    private fun start(sound: File) {
        player.setMediaItem(
            MediaItem.Builder().setUri(Uri.fromFile(sound))
                // The name the playback notification shows.
                .setMediaMetadata(MediaMetadata.Builder().setTitle(project.meta.name).build()).build()
        )
        player.prepare()
        player.play()
        dir.listFiles()?.forEach { if (it != sound) it.delete() }
    }

    /** Where playback is, in seconds from the start of the loop. */
    fun position(): Double = player.currentPosition / 1000.0

    fun stop() {
        playing = false
        rendering?.cancel()
        player.stop()
        player.clearMediaItems()
    }

    override fun release() {
        scope.cancel()
        player.release()
        dir.deleteRecursively()
    }
}

/**
 * The DTM: a piano roll for each track (the drum track has one row per drum). Tap a cell to place
 * a note of the chosen length, tap a note to remove it. Leaving the screen saves the song.
 */
@UnstableApi
@Composable
fun MusicEditorScreen(a: Actions, id: String) {
    val context = LocalContext.current
    val store = remember { ProjectStore(context, StudioKind.MUSIC) }
    val project = remember(id) { store.open(id) }
    val initial = remember(id) { project?.let { SongIo.load(it) } }
    if (project == null || initial == null) {
        LaunchedEffect(Unit) {
            a.message("\u26A0")
            a.nav.popBackStack()
        }
        return
    }
    MusicEditor(a, project, store, initial)
}

private val LOWEST = 36 // C2
private val HIGHEST = 84 // C6
private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
private fun isBlack(pitch: Int) = NAMES[pitch % 12].endsWith("#")
private fun noteName(pitch: Int) = NAMES[pitch % 12] + (pitch / 12 - 1)

@UnstableApi
@Composable
private fun MusicEditor(a: Actions, project: Project, store: ProjectStore, initial: Song) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var song by remember { mutableStateOf(initial) }
    val undos = remember { mutableStateListOf<Song>() }
    val redos = remember { mutableStateListOf<Song>() }
    var trackIndex by remember { mutableIntStateOf(song.tracks.indexOfFirst { it.instrument != Instrument.DRUMS }.coerceAtLeast(0)) }
    var stretchFrom by remember { mutableStateOf<Song?>(null) }
    var playhead by remember { mutableStateOf<Double?>(null) }
    var adding by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val player = rememberWorkPlayer(a.works, project.dir.path) { SongPlayer(context.applicationContext, project) }
    val playing = player.playing
    var changed by remember { mutableStateOf(false) }

    fun edit(next: Song) {
        if (next == song) return
        undos.add(song)
        if (undos.size > 100) undos.removeAt(0)
        redos.clear()
        song = next
        changed = true
        player.update(next)
    }

    fun save(after: () -> Unit = {}) {
        if (!changed) return after()
        val s = song
        scope.launch {
            withContext(Dispatchers.IO) {
                SongIo.save(project, s)
                ProjectStore.saveThumb(project, songThumb(s))
                store.touch(project.meta.id)
            }
            changed = false
            after()
        }
    }

    BackHandler { save { a.nav.popBackStack() } }

    LaunchedEffect(playing) {
        while (player.playing) {
            playhead = player.position()
            delay(40)
        }
        playhead = null
    }

    val track = song.tracks.getOrNull(trackIndex)

    Column(Modifier.fillMaxSize().background(Ground)) {
        EditorBar(
            canUndo = undos.isNotEmpty(),
            onUndo = { redos.add(song); song = undos.removeAt(undos.size - 1); changed = true; player.update(song) },
            canRedo = redos.isNotEmpty(),
            onRedo = { undos.add(song); song = redos.removeAt(redos.size - 1); changed = true; player.update(song) },
        ) {
            IconButton(onClick = {
                if (playing) player.stop() else player.play(song)
            }) { PlayIcon(playing) }
            Icon(Icons.Filled.Speed, "Tempo", Modifier.padding(start = 8.dp).size(20.dp))
            IconButton(onClick = { edit(song.copy(tempo = (song.tempo - 5).coerceAtLeast(Song.MIN_TEMPO))) }) { Icon(Icons.Filled.Remove, "Slower") }
            Text("${song.tempo}")
            IconButton(onClick = { edit(song.copy(tempo = (song.tempo + 5).coerceAtMost(Song.MAX_TEMPO))) }) { Icon(Icons.Filled.Add, "Faster") }
            Icon(Icons.Filled.ViewWeek, "Bars", Modifier.padding(start = 8.dp).size(20.dp))
            IconButton(onClick = { edit(SongEdit.bars(song, song.bars - 1)) }) { Icon(Icons.Filled.Remove, "Fewer bars") }
            Text("${song.bars}")
            IconButton(onClick = { edit(SongEdit.bars(song, song.bars + 1)) }) { Icon(Icons.Filled.Add, "More bars") }
            IconButton(onClick = { edit(SongEdit.repeat(song)) }) { Icon(Icons.Filled.ContentCopy, "Repeat the song") }
            ExportButton("Save as sound") {
                save()
                busy = true
                val s = song
                scope.launch {
                    val out = withContext(Dispatchers.Default) {
                        val pcm = Synth.toPcm16(Synth.render(s))
                        StudioOutput.write(context, StudioKind.MUSIC, "audio/wav", "wav") { Synth.writeWav(pcm, it) }
                    }
                    busy = false
                    if (out == null) a.message("\u26A0 folder")
                }
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }

        // Tracks.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            song.tracks.forEachIndexed { i, t ->
                ToggleSymbol(checked = i == trackIndex, onCheckedChange = { trackIndex = i }) {
                    // A muted track shows the muted speaker instead of its instrument (no dimmer color).
                    if (t.muted) Icon(Icons.AutoMirrored.Filled.VolumeOff, t.instrument.name)
                    else Icon(t.instrument.icon(), t.instrument.name)
                }
            }
            IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "New track") }
        }
        if (track != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ToggleSymbol(checked = track.muted, onCheckedChange = { edit(SongEdit.replace(song, trackIndex, track.copy(muted = it))) }) {
                    Icon(if (track.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "Mute")
                }
                AppSlider(
                    value = track.volume,
                    onValueChange = { v -> song = SongEdit.replace(song, trackIndex, track.copy(volume = v)); changed = true },
                    onValueChangeFinished = { player.update(song) },
                    modifier = Modifier.weight(1f),
                )
                ShownIconButton(enabled = song.tracks.size > 1, onClick = {
                    edit(song.copy(tracks = song.tracks.filterIndexed { i, _ -> i != trackIndex }))
                    trackIndex = trackIndex.coerceAtMost(song.tracks.size - 1)
                }) { Icon(Icons.Filled.Delete, "Delete track") }
            }
            PianoRoll(
                song, track, playhead, Modifier.weight(1f),
                onTap = { step, pitch -> edit(SongEdit.toggle(song, trackIndex, step, pitch, 1)) },
                // A long press pulled sideways sets the note's length; the whole pull is one undo step.
                onStretch = { step, pitch, to ->
                    val from = stretchFrom ?: song.also { stretchFrom = it }
                    song = SongEdit.stretch(from, trackIndex, step, pitch, to)
                },
                onStretchEnd = {
                    stretchFrom?.let { from -> val next = song; song = from; edit(next) }
                    stretchFrom = null
                },
            )
        }
    }

    if (adding) {
        AppAlertDialog(
            onDismissRequest = { adding = false },
            title = { DialogTitle(Icons.Filled.Add) },
            text = {
                Column {
                    Instrument.entries.chunked(4).forEach { row ->
                        Row {
                            row.forEach { inst ->
                                IconButton(onClick = {
                                    edit(song.copy(tracks = song.tracks + Track(inst)))
                                    trackIndex = song.tracks.size - 1
                                    adding = false
                                }) { Icon(inst.icon(), inst.name, Modifier.size(32.dp)) }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton { adding = false } },
        )
    }
}

@Composable
private fun PianoRoll(
    song: Song, track: Track, playhead: Double?, modifier: Modifier,
    onTap: (step: Int, pitch: Int) -> Unit,
    onStretch: (step: Int, pitch: Int, to: Int) -> Unit,
    onStretchEnd: () -> Unit,
) {
    val drums = track.instrument == Instrument.DRUMS
    val rows: List<Int> = if (drums) Drum.entries.map { it.pitch }.reversed() else (HIGHEST downTo LOWEST).toList()
    val cell = 28.dp
    val labelWidth = 44.dp
    val density = LocalDensity.current
    val cellPx = with(density) { cell.toPx() }
    val vertical = rememberScrollState()
    // Start around middle C.
    LaunchedEffect(drums) {
        if (!drums) vertical.scrollTo(((HIGHEST - 72) * cellPx).toInt())
    }
    Box(modifier.fillMaxWidth().verticalScroll(vertical)) {
        Row {
            Column(Modifier.width(labelWidth)) {
                rows.forEach { p ->
                    Box(
                        Modifier.height(cell).fillMaxWidth().background(if (!drums && isBlack(p)) Ground else DarkGray),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (drums) {
                            Text(Drum.entries.first { it.pitch == p }.name.take(5), fontSize = 9.sp, color = LightGray, modifier = Modifier.padding(start = 2.dp))
                        } else if (p % 12 == 0) {
                            Text(noteName(p), fontSize = 10.sp, color = LightGray, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                Canvas(
                    Modifier.size(cell * song.steps, cell * rows.size)
                        .pointerInput(song.steps, rows) {
                            detectTapGestures { o ->
                                val step = (o.x / cellPx).toInt()
                                val row = (o.y / cellPx).toInt()
                                if (step in 0 until song.steps && row in rows.indices) onTap(step, rows[row])
                            }
                        }
                        .pointerInput(song.steps, rows) {
                            var from: Offset? = null
                            detectDragGesturesAfterLongPress(
                                onDragStart = { from = it },
                                onDragEnd = { from = null; onStretchEnd() },
                                onDragCancel = { from = null; onStretchEnd() },
                            ) { change, _ ->
                                change.consume()
                                val o = from ?: return@detectDragGesturesAfterLongPress
                                val step = (o.x / cellPx).toInt()
                                val row = (o.y / cellPx).toInt()
                                if (step in 0 until song.steps && row in rows.indices) onStretch(step, rows[row], (change.position.x / cellPx).toInt())
                            }
                        }
                ) {
                    // Only the app's colors: rows and beats as #666666 lines, bars thicker.
                    for (r in 0..rows.size) drawLine(DarkGray, Offset(0f, r * cellPx), Offset(size.width, r * cellPx), strokeWidth = 0.5f)
                    for (s in 0..song.steps step 4) {
                        val bar = s % Song.STEPS_PER_BAR == 0
                        drawLine(DarkGray, Offset(s * cellPx, 0f), Offset(s * cellPx, size.height), strokeWidth = if (bar) 3f else 1f)
                    }
                    track.notes.forEach { n ->
                        val r = rows.indexOf(n.pitch)
                        if (r < 0) return@forEach
                        val tl = Offset(n.step * cellPx + 1, r * cellPx + 2)
                        val sz = Size(n.length * cellPx - 2, cellPx - 4)
                        drawRect(DarkGray, tl, sz)
                        drawRect(LightGray, tl, sz, style = Stroke(width = 1.5f))
                    }
                    playhead?.let { sec ->
                        val x = (sec / Synth.stepSeconds(song.tempo) * cellPx).toFloat()
                        drawLine(LightGray, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
                    }
                }
            }
        }
    }
}

/** The list picture of a song: its notes, small. */
fun songThumb(song: Song): Bitmap {
    val w = 320
    val h = 320
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(0xFF333333.toInt())
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint().apply { color = 0xFF666666.toInt() }
    val all = song.tracks.filter { it.instrument != Instrument.DRUMS }.flatMap { it.notes }
    if (all.isEmpty()) return bmp
    val lo = all.minOf { it.pitch } - 1
    val hi = all.maxOf { it.pitch } + 1
    val sx = w.toFloat() / song.steps
    val sy = h.toFloat() / (hi - lo + 1)
    all.forEach { n ->
        val top = (hi - n.pitch) * sy
        c.drawRect(n.step * sx, top, (n.step + n.length) * sx, top + sy.coerceAtLeast(3f), paint)
    }
    return bmp
}
