package dev.nguekwang.vnitas.studio

import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.ui.common.EditorBar
import dev.nguekwang.vnitas.ui.common.ExportButton
import dev.nguekwang.vnitas.ui.common.KeyField
import dev.nguekwang.vnitas.ui.common.ToggleSymbol
import dev.nguekwang.vnitas.ui.common.ShownIconButton
import androidx.compose.foundation.shape.RoundedCornerShape
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Square
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.LineWeight
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.nguekwang.vnitas.ui.common.AppSlider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.OkButton
import dev.nguekwang.vnitas.ui.theme.DarkGray
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Typed text is this many times the size slider high, in canvas pixels. */
private const val TEXT_SCALE = 3f

enum class ImageTool(val icon: ImageVector, val label: String) {
    BRUSH(Icons.Filled.Brush, "Brush"),
    ERASER(Icons.Filled.AutoFixNormal, "Eraser"),
    LINE(Icons.Filled.HorizontalRule, "Line"),
    RECT(Icons.Filled.CropSquare, "Rectangle"),
    OVAL(Icons.Filled.RadioButtonUnchecked, "Oval"),
    TEXT(Icons.Filled.Title, "Text"),
    FILL(Icons.Filled.FormatColorFill, "Fill"),
    PICK(Icons.Filled.Colorize, "Pick color"),
    CROP(Icons.Filled.Crop, "Crop"),
}

/** Everything an image being edited holds, with undo and redo. */
class ImageEditorState(width: Int, height: Int, layers: List<Layer>) {
    var width by mutableIntStateOf(width)
    var height by mutableIntStateOf(height)
    val layers = mutableStateListOf<Layer>().apply { addAll(layers) }
    var active by mutableIntStateOf(layers.size - 1)
    /** Bumped whenever pixels change, so the canvas draws again. */
    var tick by mutableIntStateOf(0)
    var changed = false

    private sealed interface Step
    private class Pixels(val layer: Layer, val bitmap: Bitmap, val whole: Bitmap?, val placed: android.graphics.Matrix?) : Step
    private class Whole(val width: Int, val height: Int, val layers: List<Layer>, val active: Int) : Step
    /** One layer put in at [index] (undone by taking it out), or taken out of there. */
    private class Added(val layer: Layer, val index: Int) : Step
    private class Dropped(val layer: Layer, val index: Int) : Step
    private val undos = ArrayDeque<Step>()
    private val redos = ArrayDeque<Step>()
    var canUndo by mutableStateOf(false)
    var canRedo by mutableStateOf(false)

    val layer: Layer get() = layers[active.coerceIn(0, layers.size - 1)]

    private fun push(step: Step) {
        undos.addLast(step)
        while (undos.size > MAX_STEPS) undos.removeFirst()
        redos.clear()
        changed = true
        sync()
    }

    private fun sync() {
        canUndo = undos.isNotEmpty()
        canRedo = redos.isNotEmpty()
    }

    private fun snapshot() = Whole(width, height, layers.map { it.copy() }, active)

    private fun restore(w: Whole) {
        width = w.width
        height = w.height
        layers.clear()
        layers.addAll(w.layers)
        active = w.active.coerceIn(0, layers.size - 1)
        tick++
    }

    /** Call before drawing on the active layer. */
    fun beginPixels(): Bitmap = layer.bitmap.copy(Bitmap.Config.ARGB_8888, true).also {
        push(Pixels(layer, it, layer.whole, layer.placed))
        layer.bitmap = layer.bitmap
    }

    /** Moves, sizes and turns the active layer; what leaves the canvas is kept for the next move. */
    fun movePart(by: android.graphics.Matrix) {
        push(Pixels(layer, layer.bitmap, layer.whole, layer.placed))
        layer.move(by)
        tick++
    }

    /** Changes the layers themselves (add, remove, crop, turn); undone all at once. */
    fun whole(block: ImageEditorState.() -> Unit) {
        push(snapshot())
        block()
        tick++
    }

    /** A new part: its own layer above the active one, which it then is. Undone without copying the others. */
    fun addPart(bitmap: Bitmap) {
        val index = active.coerceIn(0, layers.size - 1) + 1
        layers.add(index, Layer(bitmap))
        active = index
        push(Added(layers[index], index))
        tick++
    }

    fun undo() = step(undos, redos)
    fun redo() = step(redos, undos)

    private fun step(from: ArrayDeque<Step>, to: ArrayDeque<Step>) {
        val s = from.removeLastOrNull() ?: return
        when (s) {
            is Pixels -> {
                to.addLast(Pixels(s.layer, s.layer.bitmap.copy(Bitmap.Config.ARGB_8888, true), s.layer.whole, s.layer.placed))
                s.layer.put(s.bitmap, s.whole, s.placed)
            }
            is Whole -> {
                to.addLast(snapshot())
                restore(s)
            }
            is Added -> {
                layers.remove(s.layer)
                active = (s.index - 1).coerceIn(0, layers.size - 1)
                to.addLast(Dropped(s.layer, s.index))
            }
            is Dropped -> {
                val index = s.index.coerceAtMost(layers.size)
                layers.add(index, s.layer)
                active = index
                to.addLast(Added(s.layer, index))
            }
        }
        changed = true
        tick++
        sync()
    }

    companion object {
        const val MAX_STEPS = 20
    }
}

/**
 * The image editor: draw on a blank canvas or a photo with layers. It opens choosing: a finger
 * on a part (a layer; every line, rectangle, oval and text is its own) takes it and moves it, two
 * fingers size and turn it. A tool's symbol starts editing: one finger draws with the tool, two
 * fingers zoom and move the view, and going back returns to choosing. Text is typed into a box
 * on the picture, and the crop frame is dragged by its edges and corners. Leaving the screen
 * (back while choosing) saves the work.
 */
@UnstableApi
@Composable
fun ImageEditorScreen(a: Actions, id: String) {
    val context = LocalContext.current
    val store = remember { ProjectStore(context, StudioKind.IMAGE) }
    val project = remember(id) { store.open(id) }
    var state by remember { mutableStateOf<ImageEditorState?>(null) }
    LaunchedEffect(id) {
        val loaded = withContext(Dispatchers.IO) { project?.let { ImageDocIo.load(it) } }
        if (loaded == null) {
            a.message("\u26A0")
            a.nav.popBackStack()
        } else {
            state = ImageEditorState(loaded.first, loaded.second, loaded.third)
        }
    }
    val s = state
    if (s == null || project == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    ImageEditor(a, s, project, store)
}

@UnstableApi
@Composable
private fun ImageEditor(a: Actions, s: ImageEditorState, project: Project, store: ProjectStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    /** The tool being edited with; null while choosing parts. */
    var tool by remember { mutableStateOf<ImageTool?>(null) }
    /** How the chosen part is being moved, sized and turned by the fingers on it, in canvas pixels. */
    var partMove by remember { mutableStateOf<android.graphics.Matrix?>(null) }
    var ink by remember { mutableIntStateOf(android.graphics.Color.BLACK) }
    var brushSize by remember { mutableFloatStateOf(12f) }
    var filled by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var view by remember { mutableStateOf(IntSize.Zero) }
    var dragFrom by remember { mutableStateOf<Offset?>(null) }
    var dragTo by remember { mutableStateOf<Offset?>(null) }
    var cropRect by remember { mutableStateOf<RectF?>(null) }
    /** The top left corner of the box being typed into, in canvas pixels, and what it holds. */
    var textAt by remember { mutableStateOf<Offset?>(null) }
    var typed by remember { mutableStateOf("") }
    var showLayers by remember { mutableStateOf(false) }
    var showAdjust by remember { mutableStateOf(false) }
    var showColor by remember { mutableStateOf(false) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var busy by remember { mutableStateOf(false) }

    fun dropText() {
        textAt = null
        typed = ""
    }

    /** Draws what was typed onto the layer, where and as it is seen in the box. */
    fun commitText() {
        val at = textAt ?: return
        if (typed.isNotBlank()) {
            s.addPart(ImageOps.blank(s.width, s.height).also { ImageOps.drawText(it, typed, at.x, at.y, ink, brushSize * TEXT_SCALE) })
        }
        dropText()
    }

    // The crop frame is there as soon as the tool is chosen, around the whole picture.
    LaunchedEffect(tool, s.width, s.height) {
        cropRect = if (tool == ImageTool.CROP) CropFrame.whole(s.width, s.height) else null
    }

    fun save(after: () -> Unit = {}) {
        commitText()
        if (!s.changed) return after()
        busy = true
        val layers = s.layers.toList()
        val w = s.width
        val h = s.height
        scope.launch {
            withContext(Dispatchers.IO) {
                ImageDocIo.save(project, w, h, layers)
                store.touch(project.meta.id)
            }
            s.changed = false
            busy = false
            after()
        }
    }

    fun leave() = save { a.nav.popBackStack() }
    // Back from editing is back to choosing; back from choosing leaves.
    BackHandler {
        if (tool != null) {
            commitText()
            tool = null
        } else leave()
    }

    val addPhotoLayer = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val photo = withContext(Dispatchers.IO) { ImageOps.load(context, uri) } ?: return@launch a.message("\u26A0")
            s.whole {
                // The photo fitted inside the canvas, centered.
                val layer = ImageOps.blank(width, height)
                val scale = min(width.toFloat() / photo.width, height.toFloat() / photo.height)
                val w = photo.width * scale
                val h = photo.height * scale
                android.graphics.Canvas(layer).drawBitmap(
                    photo, null, RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG),
                )
                layers.add(active + 1, Layer(layer))
                active += 1
            }
        }
    }

    // Screen point -> canvas pixel.
    fun baseScale(): Float = if (view.width == 0) 1f else min(view.width.toFloat() / s.width, view.height.toFloat() / s.height) * 0.95f
    fun toCanvas(p: Offset): Offset {
        val scale = baseScale() * zoom
        val cx = view.width / 2f + pan.x
        val cy = view.height / 2f + pan.y
        return Offset((p.x - cx) / scale + s.width / 2f, (p.y - cy) / scale + s.height / 2f)
    }
    fun toScreen(p: Offset): Offset {
        val scale = baseScale() * zoom
        return Offset((p.x - s.width / 2f) * scale + view.width / 2f + pan.x, (p.y - s.height / 2f) * scale + view.height / 2f + pan.y)
    }

    fun strokePaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = brushSize
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = ink
        if (tool == ImageTool.ERASER) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    /**
     * The whole stroke so far, drawn once over the layer as it was before it: a see-through
     * color stays even where the stroke's own pieces overlap.
     */
    fun drawStroke(before: Bitmap, path: android.graphics.Path, dot: Offset?) {
        val c = android.graphics.Canvas(s.layer.bitmap)
        val area = RectF().also { path.computeBounds(it, true); it.inset(-brushSize, -brushSize) }
        c.clipRect(area)
        c.drawBitmap(before, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) })
        val p = strokePaint()
        if (dot != null) {
            p.style = Paint.Style.FILL
            c.drawCircle(dot.x, dot.y, brushSize / 2, p)
        } else c.drawPath(path, p)
        s.tick++
    }

    fun commitShape(from: Offset, to: Offset) {
        val part = ImageOps.blank(s.width, s.height)
        val c = android.graphics.Canvas(part)
        val p = strokePaint().apply { if (filled && tool != ImageTool.LINE) style = Paint.Style.FILL }
        val r = RectF(min(from.x, to.x), min(from.y, to.y), max(from.x, to.x), max(from.y, to.y))
        when (tool) {
            ImageTool.LINE -> c.drawLine(from.x, from.y, to.x, to.y, p)
            ImageTool.RECT -> c.drawRect(r, p)
            ImageTool.OVAL -> c.drawOval(r, p)
            else -> {}
        }
        s.addPart(part)
    }

    fun pickColor(at: Offset) {
        val x = at.x.toInt()
        val y = at.y.toInt()
        if (x !in 0 until s.width || y !in 0 until s.height) return
        val c = s.layers.asReversed().firstOrNull { it.visible && android.graphics.Color.alpha(it.bitmap.getPixel(x, y)) > 0 }
            ?.bitmap?.getPixel(x, y) ?: return
        ink = c
    }

    fun tap(at: Offset) {
        when (tool) {
            ImageTool.FILL -> {
                s.beginPixels()
                ImageOps.floodFill(s.layer.bitmap, at.x.toInt(), at.y.toInt(), ink)
                s.tick++
            }
            ImageTool.PICK -> pickColor(at)
            ImageTool.TEXT -> {
                commitText()
                textAt = at
            }
            else -> {}
        }
    }

    // The keyboard takes room from the canvas, so the box typed into and the tools stay in sight.
    Column(Modifier.fillMaxSize().background(Ground).imePadding()) {
        // Top: leave, undo, redo, layers, adjust, turn, mirror, export.
        EditorBar(canUndo = s.canUndo, onUndo = { s.undo() }, canRedo = s.canRedo, onRedo = { s.redo() }) {
            ToggleSymbol(checked = showLayers, onCheckedChange = { showLayers = it; showAdjust = false }) { Icon(Icons.Filled.Layers, "Layers") }
            ToggleSymbol(checked = showAdjust, onCheckedChange = {
                showAdjust = it; showLayers = false
                brightness = 0f; contrast = 1f; saturation = 1f
            }) { Icon(Icons.Filled.Exposure, "Adjust") }
            IconButton(onClick = {
                s.whole {
                    val w = width
                    width = height
                    height = w
                    layers.forEach { it.bitmap = ImageOps.rotateRight(it.bitmap) }
                }
            }) { Icon(Icons.Filled.RotateRight, "Turn right") }
            IconButton(onClick = { s.whole { layers.forEach { it.bitmap = ImageOps.flipHorizontal(it.bitmap) } } }) {
                Icon(Icons.Filled.Flip, "Mirror")
            }
            ExportButton("Save as a picture") {
                save()
                scope.launch {
                    busy = true
                    val flat = withContext(Dispatchers.Default) { ImageOps.flatten(s.width, s.height, s.layers.toList()) }
                    val out = withContext(Dispatchers.IO) {
                        StudioOutput.write(context, StudioKind.IMAGE, "image/png", "png") {
                            flat.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                    }
                    busy = false
                    if (out == null) a.message("\u26A0 folder")
                }
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }

        // The canvas.
        Box(
            Modifier.weight(1f).fillMaxWidth().background(Ground).clipToBounds().onSizeChanged { view = it }
                .pointerInput(tool, ink, brushSize, filled) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var multi = false
                        var moved = false
                        val start = toCanvas(down.position)
                        var drawing = false
                        var before: Bitmap? = null
                        val path = android.graphics.Path().apply { moveTo(start.x, start.y); lineTo(start.x, start.y) }
                        val startTick = s.tick
                        val cropStart = cropRect
                        var grip: CropGrip? = null
                        if (tool == null) {
                            // Choosing: the topmost part under the finger is taken; one finger moves it,
                            // two size and turn it around the point between them.
                            s.layers.indices.reversed().firstOrNull { s.layers[it].visible && ImageOps.covers(s.layers[it].bitmap, start.x, start.y) }
                                ?.let { s.active = it }
                            val m = android.graphics.Matrix()
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                val scale = baseScale() * zoom
                                val by = event.calculatePan()
                                m.postTranslate(by.x / scale, by.y / scale)
                                if (pressed.size >= 2) {
                                    val c = toCanvas(event.calculateCentroid())
                                    val z = event.calculateZoom()
                                    m.postScale(z, z, c.x, c.y)
                                    m.postRotate(event.calculateRotation(), c.x, c.y)
                                    moved = true
                                } else if ((pressed[0].position - down.position).getDistance() > 8f) moved = true
                                if (moved) partMove = android.graphics.Matrix(m)
                                event.changes.forEach { it.consume() }
                            }
                            partMove?.let { s.movePart(it) }
                            partMove = null
                            return@awaitEachGesture
                        }
                        when (tool) {
                            ImageTool.BRUSH, ImageTool.ERASER -> {
                                before = s.beginPixels()
                                drawing = true
                                drawStroke(before, path, start)
                            }
                            ImageTool.LINE, ImageTool.RECT, ImageTool.OVAL -> {
                                dragFrom = start
                                dragTo = start
                            }
                            // A finger takes the frame by whatever is within 24dp of it.
                            ImageTool.CROP -> grip = cropStart?.let { CropFrame.grip(it, start.x, start.y, 24.dp.toPx() / (baseScale() * zoom)) }
                            else -> {}
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                if (!multi) {
                                    multi = true
                                    // Two fingers: this was a zoom, not a stroke.
                                    if (drawing && s.tick != startTick) s.undo()
                                    drawing = false
                                    dragFrom = null
                                    dragTo = null
                                    if (grip != null) cropRect = cropStart
                                    grip = null
                                }
                                zoom = (zoom * event.calculateZoom()).coerceIn(0.2f, 20f)
                                pan += event.calculatePan()
                            } else if (!multi) {
                                val p = toCanvas(pressed[0].position)
                                if ((p - start).getDistance() * baseScale() * zoom > 8f) moved = true
                                if (drawing) {
                                    path.lineTo(p.x, p.y)
                                    before?.let { drawStroke(it, path, null) }
                                } else if (dragFrom != null) {
                                    // Nearly a square or a circle becomes one; there is no button for it.
                                    dragTo = if (tool == ImageTool.RECT || tool == ImageTool.OVAL) {
                                        ImageOps.shapeEnd(start.x, start.y, p.x, p.y).let { (x, y) -> Offset(x, y) }
                                    } else p
                                } else if (grip != null && cropStart != null) {
                                    cropRect = CropFrame.drag(cropStart, grip, p.x - start.x, p.y - start.y, s.width, s.height)
                                }
                            }
                            event.changes.forEach { it.consume() }
                        }
                        if (!multi) {
                            val from = dragFrom
                            val to = dragTo
                            when (tool) {
                                ImageTool.LINE, ImageTool.RECT, ImageTool.OVAL ->
                                    if (from != null && to != null && moved) commitShape(from, to)
                                ImageTool.CROP -> {}
                                else -> if (!moved) tap(start)
                            }
                        }
                        dragFrom = null
                        dragTo = null
                    }
                },
        ) {
            // Around all that is drawn on the chosen part; only looked for while choosing.
            val partFrame = remember(s.active, s.tick, tool == null) { if (tool == null) ImageOps.bounds(s.layer.bitmap) else null }
            Canvas(Modifier.fillMaxSize()) {
                s.tick // redraw when pixels change
                val scale = baseScale() * zoom
                val adjust = if (showAdjust) ColorFilter.colorMatrix(ColorMatrix(ImageOps.adjustMatrix(brightness, contrast, saturation))) else null
                withTransform({
                    translate(size.width / 2f + pan.x, size.height / 2f + pan.y)
                    scale(scale, scale, Offset.Zero)
                    translate(-s.width / 2f, -s.height / 2f)
                }) {
                    // Transparent areas show as gray.
                    drawRect(DarkGray, Offset.Zero, Size(s.width.toFloat(), s.height.toFloat()))
                    s.layers.forEachIndexed { i, l ->
                        if (!l.visible) return@forEachIndexed
                        val chosen = tool == null && i == s.active
                        val m = partMove.takeIf { chosen }
                        val native = drawContext.canvas.nativeCanvas
                        if (m != null) { native.save(); native.concat(m) }
                        drawImage(l.bitmap.asImageBitmap(), alpha = l.opacity, colorFilter = if (i == s.active) adjust else null)
                        // The chosen part's frame, light on dark so that it shows on any picture.
                        if (chosen) partFrame?.let { r ->
                            for ((color, line) in listOf(DarkGray to 4.dp, LightGray to 2.dp)) drawRoundRect(
                                color, Offset(r.left, r.top), Size(r.width(), r.height()),
                                CornerRadius(4.dp.toPx() / scale), style = Stroke(width = line.toPx() / scale),
                            )
                        }
                        if (m != null) native.restore()
                    }
                    val from = dragFrom
                    val to = dragTo
                    val preview = Color(ink)
                    val stroke = Stroke(width = brushSize)
                    if (from != null && to != null) {
                        val tl = Offset(min(from.x, to.x), min(from.y, to.y))
                        val sz = Size(abs(to.x - from.x), abs(to.y - from.y))
                        when (tool) {
                            ImageTool.LINE -> drawLine(preview, from, to, strokeWidth = brushSize)
                            ImageTool.RECT -> if (filled) drawRect(preview, tl, sz) else drawRect(preview, tl, sz, style = stroke)
                            ImageTool.OVAL -> if (filled) drawOval(preview, tl, sz) else drawOval(preview, tl, sz, style = stroke)
                            else -> {}
                        }
                    }
                    // The crop frame: a line with a handle at each corner, light on dark so that it
                    // shows on any picture.
                    cropRect?.takeIf { tool == ImageTool.CROP }?.let { r ->
                        val arm = min(20.dp.toPx() / scale, min(r.width(), r.height()) / 3)
                        for ((color, line, handle) in listOf(Triple(DarkGray, 4.dp, 8.dp), Triple(LightGray, 2.dp, 6.dp))) {
                            drawRect(color, Offset(r.left, r.top), Size(r.width(), r.height()), style = Stroke(width = line.toPx() / scale))
                            for ((x, dx) in listOf(r.left to arm, r.right to -arm)) for ((y, dy) in listOf(r.top to arm, r.bottom to -arm)) {
                                drawLine(color, Offset(x, y), Offset(x + dx, y), strokeWidth = handle.toPx() / scale, cap = StrokeCap.Square)
                                drawLine(color, Offset(x, y), Offset(x, y + dy), strokeWidth = handle.toPx() / scale, cap = StrokeCap.Square)
                            }
                        }
                    }
                }
            }
            // Typed where it will stand: a box on the picture, in the chosen color and size.
            textAt?.let { at ->
                val focus = remember { FocusRequester() }
                LaunchedEffect(at) { focus.requestFocus() }
                val corner = toScreen(at)
                val gap = 4.dp
                BasicTextField(
                    value = typed, onValueChange = { typed = it },
                    textStyle = TextStyle(
                        color = Color(ink), fontFamily = FontFamily.Default,
                        fontSize = with(LocalDensity.current) { (brushSize * TEXT_SCALE * baseScale() * zoom).toSp() },
                    ),
                    cursorBrush = SolidColor(Color(ink)),
                    modifier = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset { IntOffset(corner.x.roundToInt() - gap.roundToPx(), corner.y.roundToInt() - gap.roundToPx()) }
                        .border(1.dp, DarkGray, RoundedCornerShape(8.dp)).padding(gap)
                        .widthIn(min = 48.dp).focusRequester(focus),
                )
            }
            // Cancel and done, for the text being typed or a crop frame that was moved.
            val crop = cropRect?.takeIf { tool == ImageTool.CROP && it != CropFrame.whole(s.width, s.height) }
            val pending: Pair<() -> Unit, () -> Unit>? = when {
                textAt != null -> ({ dropText() } to { commitText() })
                crop != null -> ({ cropRect = CropFrame.whole(s.width, s.height) } to {
                    s.whole {
                        val l = crop.left.roundToInt().coerceIn(0, width - 1)
                        val t = crop.top.roundToInt().coerceIn(0, height - 1)
                        val w = crop.width().roundToInt().coerceIn(1, width - l)
                        val h = crop.height().roundToInt().coerceIn(1, height - t)
                        layers.forEach { it.bitmap = ImageOps.crop(it.bitmap, l, t, w, h) }
                        width = w
                        height = h
                    }
                    cropRect = CropFrame.whole(s.width, s.height)
                    zoom = 1f
                    pan = Offset.Zero
                })
                else -> null
            }
            pending?.let { (cancel, done) ->
                Row(Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(RoundedCornerShape(percent = 50)).background(Ground)) {
                    IconButton(onClick = cancel) { Icon(Icons.Filled.Close, "Cancel") }
                    IconButton(onClick = done) { Icon(Icons.Filled.Check, "Done") }
                }
            }
        }

        if (showLayers) LayersPanel(s, onAddPhoto = {
            addPhotoLayer.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        if (showAdjust) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SliderRow(Icons.Filled.LightMode, "Brightness", brightness, -1f..1f) { brightness = it }
                SliderRow(Icons.Filled.Contrast, "Contrast", contrast, 0f..2f) { contrast = it }
                SliderRow(Icons.Filled.Palette, "Saturation", saturation, 0f..2f) { saturation = it }
                // Centered (AGENTS.md), cancel then apply as in every dialog.
                Row(Modifier.align(Alignment.CenterHorizontally)) {
                    IconButton(onClick = { showAdjust = false }) { Icon(Icons.Filled.Close, "Cancel") }
                    IconButton(onClick = {
                        val m = ImageOps.adjustMatrix(brightness, contrast, saturation)
                        s.beginPixels()
                        s.layer.bitmap = ImageOps.adjust(s.layer.bitmap, m)
                        s.tick++
                        showAdjust = false
                    }) { Icon(Icons.Filled.Check, "Apply") }
                }
            }
        }

        // Bottom: color, size and filled shapes while editing, then the tools. Their room is kept
        // while choosing, so the picture stays where it is between the two.
        if (tool == null) Spacer(Modifier.height(48.dp))
        else Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(ink)).border(1.dp, DarkGray, CircleShape)
                    .clickable { showColor = true }
            )
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.LineWeight, "Size", Modifier.size(20.dp))
            AppSlider(value = brushSize, onValueChange = { brushSize = it }, valueRange = 1f..200f, modifier = Modifier.weight(1f))
            ToggleSymbol(checked = filled, onCheckedChange = { filled = it }) {
                Icon(if (filled) Icons.Filled.Square else Icons.Filled.CropSquare, "Filled shapes")
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            ImageTool.entries.forEach { t ->
                ToggleSymbol(checked = tool == t, onCheckedChange = {
                    commitText()
                    tool = t
                }) {
                    Icon(t.icon, t.label)
                }
            }
        }
    }

    if (showColor) ColorDialog(ink, onDismiss = { showColor = false }) { ink = it; showColor = false }
}

@Composable
private fun LayersPanel(s: ImageEditorState, onAddPhoto: () -> Unit) {
    Surface(color = Ground) {
        Column(Modifier.fillMaxWidth()) {
            Row {
                IconButton(onClick = {
                    s.whole {
                        layers.add(active + 1, Layer(ImageOps.blank(width, height)))
                        active += 1
                    }
                }) { Icon(Icons.Filled.Add, "New layer") }
                IconButton(onClick = onAddPhoto) { Icon(Icons.Filled.AddPhotoAlternate, "Photo as a layer") }
                ShownIconButton(enabled = s.active < s.layers.size - 1, onClick = {
                    s.whole {
                        val l = layers.removeAt(active)
                        layers.add(active + 1, l)
                        active += 1
                    }
                }) { Icon(Icons.Filled.ArrowUpward, "Up") }
                ShownIconButton(enabled = s.active > 0, onClick = {
                    s.whole {
                        val l = layers.removeAt(active)
                        layers.add(active - 1, l)
                        active -= 1
                    }
                }) { Icon(Icons.Filled.ArrowDownward, "Down") }
                ShownIconButton(enabled = s.active > 0, onClick = {
                    s.whole {
                        val top = layers[active]
                        val below = layers[active - 1]
                        android.graphics.Canvas(below.bitmap).drawBitmap(
                            top.bitmap, 0f, 0f, Paint().apply { alpha = (top.opacity * 255).toInt() },
                        )
                        layers.removeAt(active)
                        active -= 1
                    }
                }) { Icon(Icons.Filled.MergeType, "Merge down") }
                ShownIconButton(enabled = s.layers.size > 1, onClick = {
                    s.whole {
                        layers.removeAt(active)
                        active = active.coerceAtMost(layers.size - 1).coerceAtLeast(0)
                    }
                }) { Icon(Icons.Filled.Delete, "Delete layer") }
            }
            LazyColumn(Modifier.heightIn(max = 200.dp)) {
                // Top layer first, as they stack.
                val order = s.layers.indices.reversed().toList()
                itemsIndexed(order) { _, i ->
                    val l = s.layers[i]
                    var opacity by remember(l, s.tick) { mutableFloatStateOf(l.opacity) }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { s.active = i }
                            .background(if (i == s.active) DarkGray else Ground)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        s.tick
                        androidx.compose.foundation.Image(
                            l.bitmap.asImageBitmap(), null,
                            Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(DarkGray),
                        )
                        IconButton(onClick = { s.whole { l.visible = !l.visible } }) {
                            Icon(if (l.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, "Show")
                        }
                        Icon(Icons.Filled.Opacity, "Opacity", Modifier.size(18.dp))
                        AppSlider(
                            value = opacity, onValueChange = { opacity = it; l.opacity = it; s.tick++ },
                            onValueChangeFinished = { s.changed = true },
                            valueRange = 0f..1f, modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SliderRow(icon: ImageVector, label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        AppSlider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
    }
}

/**
 * Colors for the picture (not for the app): a row of ready colors, the color's code to type or
 * paste, then hue, strength, brightness and see-through.
 */
@Composable
fun ColorDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    var alpha by remember { mutableFloatStateOf(android.graphics.Color.alpha(initial) / 255f) }
    fun mixed() = android.graphics.Color.HSVToColor((alpha * 255).toInt(), floatArrayOf(h, sat, v))
    // A typed code is kept to the digit; the sliders alone would round it.
    var exact by remember { mutableStateOf<Int?>(initial) }
    var code by remember { mutableStateOf(ColorCode.text(initial)) }
    val current = exact ?: mixed()
    fun show(color: Int) {
        val t = FloatArray(3)
        android.graphics.Color.colorToHSV(color, t)
        h = t[0]; sat = t[1]; v = t[2]; alpha = android.graphics.Color.alpha(color) / 255f
        exact = color
    }
    fun slide(change: () -> Unit) {
        change()
        exact = null
        code = ColorCode.text(mixed())
    }
    val ready = listOf(
        0xFF333333, 0xFF666666, 0xFFCCCCCC, 0xFFF3F3F3, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047,
        0xFF00ACC1, 0xFF1E88E5, 0xFF3949AB, 0xFF8E24AA, 0xFFD81B60, 0xFF6D4C41, 0xFFFFCCBC, 0xFFB2DFDB,
    ).map { it.toInt() }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(current)).border(1.dp, DarkGray, CircleShape))
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ready.chunked(8).forEach { row ->
                    Row {
                        row.forEach { c ->
                            Box(
                                Modifier.padding(3.dp).size(26.dp).clip(CircleShape).background(Color(c))
                                    .border(1.dp, DarkGray, CircleShape)
                                    .clickable {
                                        show(c)
                                        code = ColorCode.text(c)
                                    }
                            )
                        }
                    }
                }
                KeyField(code, { code = it; ColorCode.parse(it)?.let(::show) }, Icons.Filled.Tag, "Color code", "#RRGGBB")
                SliderRow(Icons.Filled.Palette, "Hue", h, 0f..360f) { slide { h = it } }
                SliderRow(Icons.Filled.Contrast, "Saturation", sat, 0f..1f) { slide { sat = it } }
                SliderRow(Icons.Filled.LightMode, "Brightness", v, 0f..1f) { slide { v = it } }
                SliderRow(Icons.Filled.Opacity, "Opacity", alpha, 0f..1f) { slide { alpha = it } }
            }
        },
        confirmButton = { OkButton(onClick = { onPick(current) }) },
        dismissButton = { CancelButton(onDismiss) },
    )
}
