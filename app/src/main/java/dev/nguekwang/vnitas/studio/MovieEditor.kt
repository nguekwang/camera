package dev.nguekwang.vnitas.studio

import dev.nguekwang.vnitas.ui.common.ToggleSymbol
import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import dev.nguekwang.vnitas.ui.common.PlayIcon
import dev.nguekwang.vnitas.ui.common.EditorBar
import dev.nguekwang.vnitas.ui.common.ShownIconButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import dev.nguekwang.vnitas.ui.common.NameDialog
import dev.nguekwang.vnitas.ui.common.TimeText
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.playback.WorkPlayer
import dev.nguekwang.vnitas.playback.rememberWorkPlayer
import dev.nguekwang.vnitas.playback.isUnderWay
import dev.nguekwang.vnitas.ui.video.AppPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.DialogTitle
import dev.nguekwang.vnitas.ui.theme.DarkGray
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/** Plays the preview of a movie. */
@UnstableApi
class MoviePlayer(context: Context) : WorkPlayer {
    override val player: CompositionPlayer = CompositionPlayer.Builder(context).setAudioAttributes(AppPlayer.SOUND, true).build()

    var playing by mutableStateOf(false)
        private set

    init {
        player.addListener(object : Player.Listener {
            // Also paused and played from the notification.
            override fun onEvents(p: Player, events: Player.Events) { playing = p.isUnderWay }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("MovieEditor", "preview", error)
            }
        })
    }

    override fun release() = player.release()
}

/**
 * The movie (MV) editor: a preview on top, the clips in order below. Add videos and pictures
 * (from the phone, or pictures made in the studio), cut videos, set how long pictures show,
 * add a caption, and lay music (a file or a song made in the studio) under the whole movie.
 */
@UnstableApi
@Composable
fun MovieEditorScreen(a: Actions, id: String) {
    val context = LocalContext.current
    val store = remember { ProjectStore(context, StudioKind.VIDEO) }
    val project = remember(id) { store.open(id) }
    val initial = remember(id) { project?.let { MovieIo.load(it) } }
    if (project == null || initial == null) {
        LaunchedEffect(Unit) {
            a.message("\u26A0")
            a.nav.popBackStack()
        }
        return
    }
    MovieEditor(a, project, store, initial)
}

@UnstableApi
@Composable
private fun MovieEditor(a: Actions, project: Project, store: ProjectStore, initial: Movie) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var movie by remember { mutableStateOf(initial) }
    val undos = remember { mutableStateListOf<Movie>() }
    val redos = remember { mutableStateListOf<Movie>() }
    var selected by remember { mutableIntStateOf(-1) }
    var changed by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<Float?>(null) }
    var choosing by remember { mutableStateOf<StudioKind?>(null) }
    var captioning by remember { mutableStateOf(false) }
    val frames = remember { mutableStateMapOf<String, Bitmap?>() }
    val work = rememberWorkPlayer(a.works, project.dir.path) { MoviePlayer(context.applicationContext) }
    val player = work.player
    val playing = work.playing

    fun edit(next: Movie) {
        if (next == movie) return
        undos.add(movie)
        if (undos.size > 50) undos.removeAt(0)
        redos.clear()
        movie = next
        changed = true
        // Also when paused from the notification: what it would resume is no longer this movie.
        player.stop()
    }

    fun save(after: () -> Unit = {}) {
        if (!changed) return after()
        val m = movie
        scope.launch {
            withContext(Dispatchers.IO) {
                MovieIo.save(project, m)
                m.clips.firstOrNull()?.let { c -> MovieIo.frame(context, project, c)?.let { ProjectStore.saveThumb(project, it) } }
                store.touch(project.meta.id)
            }
            changed = false
            after()
        }
    }

    BackHandler { save { a.nav.popBackStack() } }

    // Pictures and videos from the phone. Android keeps the permission so the movie opens later.
    val pickClips = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val clips = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    val mime = context.contentResolver.getType(uri) ?: ""
                    when {
                        mime.startsWith("image/") -> Clip(uri.toString(), image = true)
                        mime.startsWith("video/") -> Clip(uri.toString(), image = false, sourceMs = MovieIo.videoLengthMs(context, uri))
                        else -> null
                    }
                }
            }
            edit(movie.copy(clips = movie.clips + clips))
        }
    }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        edit(movie.copy(music = MusicBed(uri.toString())))
    }

    Column(Modifier.fillMaxSize().background(Ground)) {
        EditorBar(
            canUndo = undos.isNotEmpty(),
            onUndo = { redos.add(movie); movie = undos.removeAt(undos.size - 1); changed = true },
            canRedo = redos.isNotEmpty(),
            onRedo = { undos.add(movie); movie = redos.removeAt(redos.size - 1); changed = true },
        ) {
            ShownIconButton(enabled = movie.clips.isNotEmpty(), onClick = {
                if (playing) {
                    player.stop()
                } else {
                    val m = movie
                    scope.launch {
                        val comp = withContext(Dispatchers.IO) { MovieIo.composition(context, project, m) }
                        if (comp == null || m != movie) return@launch
                        // A file that is gone or whose length cannot be read.
                        runCatching {
                            player.setComposition(comp)
                            player.prepare()
                            player.play()
                        }.onFailure {
                            Log.w("MovieEditor", "preview", it)
                            a.message("\u26A0")
                        }
                    }
                }
            }) { PlayIcon(playing) }
            IconButton(onClick = { pickClips.launch(arrayOf("image/*", "video/*")) }) { Icon(Icons.Filled.AddPhotoAlternate, "Add videos and pictures") }
            IconButton(onClick = { choosing = StudioKind.IMAGE }) { Icon(Icons.Filled.Brush, "Add a studio picture") }
            IconButton(onClick = { pickMusic.launch(arrayOf("audio/*")) }) { Icon(Icons.Filled.LibraryMusic, "Music from a file") }
            IconButton(onClick = { choosing = StudioKind.MUSIC }) { Icon(Icons.Filled.Piano, "Music from a studio song") }
            ShownIconButton(enabled = movie.clips.isNotEmpty() && exporting == null, onClick = {
                save()
                val m = movie
                exporting = 0f
                scope.launch {
                    val comp = withContext(Dispatchers.IO) { MovieIo.composition(context, project, m) }
                    val ok = comp?.let { c -> export(context, c) { exporting = it } }
                    val out = ok?.let { file ->
                        withContext(Dispatchers.IO) {
                            StudioOutput.copy(context, StudioKind.VIDEO, "video/mp4", "mp4", file).also { file.delete() }
                        }
                    }
                    exporting = null
                    if (out == null) a.message("\u26A0")
                }
            }) { Icon(Icons.Filled.Save, "Save as a video") }
        }
        exporting?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }

        // Preview.
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(movie.width.toFloat() / movie.height).clip(RoundedCornerShape(8.dp)).background(DarkGray)) {
                AndroidView(
                    factory = { SurfaceView(it).also { v -> player.setVideoSurfaceView(v) } },
                    modifier = Modifier.fillMaxSize(),
                    // The player may play on without this screen.
                    onRelease = { player.clearVideoSurfaceView(it) },
                )
                if (!playing) {
                    val c = movie.clips.getOrNull(selected.coerceAtLeast(0))
                    val f = c?.let { frames[it.source + it.startMs] }
                    if (f != null) Image(f.asImageBitmap(), null, Modifier.fillMaxSize().background(Ground), contentScale = ContentScale.Fit)
                }
            }
        }

        // Length, music.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Timer, "Length", Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            TimeText(MovieEdit.totalMs(movie))
            Spacer(Modifier.weight(1f))
            val bed = movie.music
            if (bed != null) {
                Icon(Icons.Filled.MusicNote, "Music", Modifier.size(18.dp))
                Slider(
                    value = bed.volume, onValueChange = { movie = movie.copy(music = bed.copy(volume = it)); changed = true },
                    modifier = Modifier.width(140.dp),
                )
                IconButton(onClick = { edit(movie.copy(music = null)) }) { Icon(Icons.Filled.MusicOff, "No music") }
            }
        }

        // Clips.
        LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(movie.clips) { i, clip ->
                val key = clip.source + clip.startMs
                LaunchedEffect(key) {
                    if (key !in frames) frames[key] = withContext(Dispatchers.IO) { MovieIo.frame(context, project, clip) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = if (i == 0) 8.dp else 0.dp)) {
                    Box(
                        // The chosen clip has a #666666 ring around it, apart from the tile (lines are
                        // #666666, AGENTS.md); the others have none.
                        Modifier.size(80.dp)
                            .border(2.dp, if (i == selected) DarkGray else Ground, RoundedCornerShape(12.dp))
                            .padding(4.dp).clip(RoundedCornerShape(8.dp)).background(DarkGray)
                            .clickable { selected = if (selected == i) -1 else i },
                        contentAlignment = Alignment.Center,
                    ) {
                        val f = frames[key]
                        if (f != null) Image(f.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (clip.text.isNotBlank()) Icon(Icons.Filled.Title, null, Modifier.align(Alignment.TopEnd).size(14.dp))
                        if (clip.muted) Icon(Icons.AutoMirrored.Filled.VolumeOff, null, Modifier.align(Alignment.TopStart).size(14.dp))
                    }
                    TimeText(clip.lengthMs, color = LightGray)
                }
            }
        }

        // The chosen clip.
        movie.clips.getOrNull(selected)?.let { clip ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                if (clip.image) {
                    // Whole seconds, so the length reads like every other time in the app.
                    var seconds by remember(selected, clip.durationMs) { mutableFloatStateOf((clip.durationMs / 1000f).coerceIn(1f, 15f)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Timer, "Seconds", Modifier.size(20.dp))
                        Slider(
                            value = seconds, onValueChange = { seconds = it }, valueRange = 1f..15f, steps = 13,
                            onValueChangeFinished = { edit(MovieEdit.replace(movie, selected, clip.copy(durationMs = (seconds * 1000).toLong()))) },
                            modifier = Modifier.weight(1f),
                        )
                        TimeText(seconds.toLong() * 1000)
                    }
                } else if (clip.sourceMs > 0) {
                    val end = if (clip.endMs > 0) clip.endMs else clip.sourceMs
                    var range by remember(selected, clip.startMs, end) { mutableStateOf(clip.startMs.toFloat()..end.toFloat()) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.ContentCut, "Cut", Modifier.size(20.dp))
                        RangeSlider(
                            value = range, onValueChange = { range = it }, valueRange = 0f..clip.sourceMs.toFloat(),
                            onValueChangeFinished = {
                                val s = range.start.toLong()
                                val e = range.endInclusive.toLong().let { if (it >= clip.sourceMs - 50) 0L else it }
                                edit(MovieEdit.replace(movie, selected, clip.copy(startMs = s, endMs = e)))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row {
                    ShownIconButton(enabled = selected > 0, onClick = { edit(MovieEdit.move(movie, selected, selected - 1)); selected-- }) {
                        Icon(Icons.Filled.ChevronLeft, "Earlier")
                    }
                    ShownIconButton(enabled = selected < movie.clips.size - 1, onClick = { edit(MovieEdit.move(movie, selected, selected + 1)); selected++ }) {
                        Icon(Icons.Filled.ChevronRight, "Later")
                    }
                    IconButton(onClick = { captioning = true }) { Icon(Icons.Filled.Title, "Caption") }
                    if (!clip.image) {
                        ToggleSymbol(checked = clip.muted, onCheckedChange = { edit(MovieEdit.replace(movie, selected, clip.copy(muted = it))) }) {
                            Icon(if (clip.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "Clip sound")
                        }
                    }
                    IconButton(onClick = {
                        edit(movie.copy(clips = movie.clips.toMutableList().also { it.add(selected + 1, clip) }))
                    }) { Icon(Icons.Filled.ContentCopy, "Copy") }
                    IconButton(onClick = { edit(MovieEdit.remove(movie, selected)); selected = -1 }) { Icon(Icons.Filled.Delete, "Remove") }
                }
            }
        }
    }

    if (captioning) {
        val clip = movie.clips.getOrNull(selected)
        if (clip == null) captioning = false else {
            NameDialog(Icons.Filled.Title, clip.text, onDismiss = { captioning = false }, singleLine = false, valid = { true }) { text ->
                edit(MovieEdit.replace(movie, selected, clip.copy(text = text)))
                captioning = false
            }
        }
    }

    choosing?.let { kind ->
        val works = remember(kind) { ProjectStore(context, kind).list() }
        AppAlertDialog(
            onDismissRequest = { choosing = null },
            title = { DialogTitle(kind.icon()) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(works, key = { it.meta.id }) { w ->
                        Text(
                            w.meta.name,
                            modifier = Modifier.fillMaxWidth().clickable {
                                choosing = null
                                scope.launch {
                                    val name = withContext(Dispatchers.Default) {
                                        when (kind) {
                                            StudioKind.IMAGE -> ImageDocIo.render(w)?.let { bmp ->
                                                val n = MovieIo.ownName("png")
                                                File(project.dir, n).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                                n
                                            }
                                            StudioKind.MUSIC -> SongIo.load(w)?.let { song ->
                                                val n = MovieIo.ownName("wav")
                                                SongIo.renderTo(song, File(project.dir, n))
                                                n
                                            }
                                            StudioKind.VIDEO -> null
                                        }
                                    }
                                    when {
                                        name == null -> a.message("\u26A0")
                                        kind == StudioKind.IMAGE -> edit(movie.copy(clips = movie.clips + Clip(name, image = true)))
                                        else -> edit(movie.copy(music = MusicBed(name)))
                                    }
                                }
                            }.padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton { choosing = null } },
        )
    }

    if (exporting != null) {
        // Keeps the screen from being left while the movie is written.
        BackHandler {}
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}

/** Writes the movie to a temporary MP4. Returns the file, or null if it failed. */
@UnstableApi
private suspend fun export(context: android.content.Context, composition: Composition, progress: (Float) -> Unit): File? {
    val file = File(context.cacheDir, "movie_${System.currentTimeMillis()}.mp4")
    return suspendCancellableCoroutine { cont ->
        val transformer = Transformer.Builder(context)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (cont.isActive) cont.resume(file)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    file.delete()
                    if (cont.isActive) cont.resume(null)
                }
            })
            .build()
        transformer.start(composition, file.path)
        val holder = ProgressHolder()
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                if (!cont.isActive) return
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress / 100f)
                handler.postDelayed(this, 300)
            }
        }
        handler.post(tick)
        cont.invokeOnCancellation {
            handler.post { transformer.cancel() }
            file.delete()
        }
    }
}
