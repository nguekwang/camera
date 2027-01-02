package dev.nguekwang.vnitas.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.serialization.Serializable
import java.io.File

/** What project.json of an image holds. Layers are PNG files next to it, bottom first. */
@Serializable
data class ImageFile(val width: Int, val height: Int, val layers: List<LayerFile>)

@Serializable
data class LayerFile(val file: String, val visible: Boolean = true, val opacity: Float = 1f)

/**
 * One layer while editing. [bitmap] is drawn on directly. A layer that was moved, sized or turned
 * keeps the picture from before ([whole]) and how it is placed, so that what leaves the canvas
 * comes back when it is moved again; drawing on it or setting [bitmap] lets that go.
 */
class Layer(bitmap: Bitmap, var visible: Boolean = true, var opacity: Float = 1f) {
    var bitmap: Bitmap = bitmap
        set(value) { field = value; whole = null; placed = null }
    var whole: Bitmap? = null
        private set
    var placed: Matrix? = null
        private set

    fun copy() = Layer(bitmap.copy(Bitmap.Config.ARGB_8888, true), visible, opacity).also { it.whole = whole; it.placed = placed }

    /** Moves, sizes and turns what is on the layer by [by]. */
    fun move(by: Matrix) {
        val from = whole ?: bitmap
        val to = Matrix(placed ?: Matrix()).apply { postConcat(by) }
        put(ImageOps.transform(from, to), from, to)
    }

    fun put(bitmap: Bitmap, whole: Bitmap?, placed: Matrix?) {
        this.bitmap = bitmap
        this.whole = whole
        this.placed = placed
    }
}

/** Pixel work on layers, kept free of the screen so it can be tested. */
object ImageOps {
    /** The longest side a canvas may have (memory). */
    const val MAX_SIDE = 4096

    fun blank(width: Int, height: Int, color: Int? = null): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { if (color != null) it.eraseColor(color) }

    /** The layers drawn together, bottom first, as they are seen. */
    fun flatten(width: Int, height: Int, layers: List<Layer>, background: Int? = null): Bitmap {
        val out = blank(width, height, background)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for (l in layers) {
            if (!l.visible) continue
            paint.alpha = (l.opacity * 255).toInt().coerceIn(0, 255)
            canvas.drawBitmap(l.bitmap, 0f, 0f, paint)
        }
        return out
    }

    /**
     * Fills the area around ([x], [y]) whose colors are within [tolerance] (0-255 per channel)
     * of the color there, with [color]. Returns how many pixels changed.
     */
    fun floodFill(bitmap: Bitmap, x: Int, y: Int, color: Int, tolerance: Int = 32): Int {
        val w = bitmap.width
        val h = bitmap.height
        if (x !in 0 until w || y !in 0 until h) return 0
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        val target = px[y * w + x]
        if (target == color) return 0
        fun near(c: Int): Boolean {
            for (shift in intArrayOf(24, 16, 8, 0)) {
                if (kotlin.math.abs(((c ushr shift) and 0xFF) - ((target ushr shift) and 0xFF)) > tolerance) return false
            }
            return true
        }
        val seen = BooleanArray(w * h)
        val stack = ArrayDeque<Int>()
        stack.addLast(y * w + x)
        var changed = 0
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (seen[i]) continue
            val cy = i / w
            var lx = i % w
            while (lx > 0 && !seen[cy * w + lx - 1] && near(px[cy * w + lx - 1])) lx--
            var cx = lx
            while (cx < w && !seen[cy * w + cx] && near(px[cy * w + cx])) {
                val j = cy * w + cx
                seen[j] = true
                px[j] = color
                changed++
                if (cy > 0 && !seen[j - w] && near(px[j - w])) stack.addLast(j - w)
                if (cy < h - 1 && !seen[j + w] && near(px[j + w])) stack.addLast(j + w)
                cx++
            }
        }
        bitmap.setPixels(px, 0, w, 0, 0, w, h)
        return changed
    }

    /** A copy of [src] cut to the rectangle. */
    fun crop(src: Bitmap, left: Int, top: Int, width: Int, height: Int): Bitmap {
        val out = blank(width, height)
        Canvas(out).drawBitmap(src, -left.toFloat(), -top.toFloat(), null)
        return out
    }

    /** A copy of [src] turned a quarter to the right. */
    fun rotateRight(src: Bitmap): Bitmap =
        Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(90f) }, true)
            .copy(Bitmap.Config.ARGB_8888, true)

    /** A copy of [src] mirrored left to right. */
    fun flipHorizontal(src: Bitmap): Bitmap =
        Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postScale(-1f, 1f) }, true)
            .copy(Bitmap.Config.ARGB_8888, true)

    /** A copy of [src] moved, sized and turned by [matrix], cut to the canvas. */
    fun transform(src: Bitmap, matrix: android.graphics.Matrix): Bitmap {
        val out = blank(src.width, src.height)
        Canvas(out).drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** Whether something is drawn on [bitmap] at ([x], [y]). */
    fun covers(bitmap: Bitmap, x: Float, y: Float): Boolean {
        val px = x.toInt()
        val py = y.toInt()
        return px in 0 until bitmap.width && py in 0 until bitmap.height && bitmap.getPixel(px, py) ushr 24 != 0
    }

    /** The smallest frame around all that is drawn on [bitmap]; null when it is empty. */
    fun bounds(bitmap: Bitmap): RectF? {
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        var left = w
        var top = h
        var right = -1
        var bottom = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) if (px[row + x] ushr 24 != 0) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                bottom = y
            }
        }
        return if (right < 0) null else RectF(left.toFloat(), top.toFloat(), right + 1f, bottom + 1f)
    }

    /**
     * The color matrix for brightness (-1..1), contrast (0..2, 1 = unchanged) and
     * saturation (0..2, 1 = unchanged), as 20 numbers (Android's ColorMatrix layout).
     */
    fun adjustMatrix(brightness: Float, contrast: Float, saturation: Float): FloatArray {
        val m = ColorMatrix()
        m.setSaturation(saturation)
        val t = (1 - contrast) * 128f + brightness * 255f
        val c = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, t,
                0f, contrast, 0f, 0f, t,
                0f, 0f, contrast, 0f, t,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        m.postConcat(c)
        return m.array.copyOf()
    }

    /** A copy of [src] with [adjustMatrix] applied. */
    fun adjust(src: Bitmap, matrix: FloatArray): Bitmap {
        val out = blank(src.width, src.height)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
        return out
    }

    /**
     * Where a drag from ([fromX], [fromY]) to ([toX], [toY]) ends when the shape must be as wide
     * as it is high (a square, a circle): the longer side wins, the direction stays.
     */
    fun squareEnd(fromX: Float, fromY: Float, toX: Float, toY: Float): Pair<Float, Float> {
        val dx = toX - fromX
        val dy = toY - fromY
        val side = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
        return (fromX + if (dx < 0) -side else side) to (fromY + if (dy < 0) -side else side)
    }

    /** Sides this close to each other (the shorter at least 9/10 of the longer) are meant to be equal. */
    fun nearSquare(w: Float, h: Float): Boolean {
        val long = maxOf(kotlin.math.abs(w), kotlin.math.abs(h))
        return long > 0f && minOf(kotlin.math.abs(w), kotlin.math.abs(h)) >= long * 0.9f
    }

    /** Where a shape's drag ends: on a square or circle when it is [nearSquare], else where the finger is. */
    fun shapeEnd(fromX: Float, fromY: Float, toX: Float, toY: Float): Pair<Float, Float> =
        if (nearSquare(toX - fromX, toY - fromY)) squareEnd(fromX, fromY, toX, toY) else toX to toY

    /** The paint typed text is drawn with; the box typed into uses the same letters at the same size. */
    fun textPaint(color: Int, size: Float): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = Typeface.DEFAULT
    }

    /** Draws [text] with its top left corner at ([x], [y]); lines break only where the text does. */
    fun drawText(bitmap: Bitmap, text: String, x: Float, y: Float, color: Int, size: Float) {
        val paint = textPaint(color, size)
        val width = kotlin.math.ceil(text.lines().maxOf { Layout.getDesiredWidth(it, paint) }).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setIncludePad(false).build()
        val canvas = Canvas(bitmap)
        canvas.translate(x, y)
        layout.draw(canvas)
    }

    /** Fits ([w], [h]) inside [MAX_SIDE] keeping the shape. */
    fun fit(w: Int, h: Int, max: Int = MAX_SIDE): Pair<Int, Int> {
        val scale = minOf(1.0, max.toDouble() / maxOf(w, h))
        return maxOf(1, (w * scale).toInt()) to maxOf(1, (h * scale).toInt())
    }

    /** Reads a picture, turned the way the camera held it, no bigger than [MAX_SIDE]. */
    fun load(context: Context, uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val raw = context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { ExifInterface(it).rotationDegrees }
        }.getOrDefault(0)
        val turned = if (rotation != 0) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rotation.toFloat()) }, true) else raw
        val (w, h) = fit(turned.width, turned.height)
        val sized = if (w != turned.width || h != turned.height) Bitmap.createScaledBitmap(turned, w, h, true) else turned
        sized.copy(Bitmap.Config.ARGB_8888, true)
    }.getOrNull()
}

/** A color as the code people type: #RRGGBB, or #AARRGGBB when it is see-through. */
object ColorCode {
    fun text(color: Int): String {
        val opaque = color ushr 24 == 255
        return "#" + (if (opaque) "%06X" else "%08X").format(if (opaque) color shl 8 ushr 8 else color)
    }

    /** The color [code] names, or null while it is not a whole code. The # may be left out. */
    fun parse(code: String): Int? {
        val hex = code.trim().removePrefix("#")
        if (hex.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
        return when (hex.length) {
            6 -> hex.toInt(16) or (255 shl 24)
            8 -> hex.toLong(16).toInt()
            else -> null
        }
    }
}

/** Where the crop frame is held: an edge, a corner, or its inside (which moves it). */
enum class CropGrip(val left: Boolean = false, val top: Boolean = false, val right: Boolean = false, val bottom: Boolean = false) {
    LEFT(left = true), TOP(top = true), RIGHT(right = true), BOTTOM(bottom = true),
    TOP_LEFT(left = true, top = true), TOP_RIGHT(top = true, right = true),
    BOTTOM_LEFT(left = true, bottom = true), BOTTOM_RIGHT(right = true, bottom = true),
    MOVE,
}

/** The crop frame's moves, in canvas pixels, kept free of the screen so they can be tested. */
object CropFrame {
    /** The smallest side a frame may have. */
    const val MIN = 8f

    /** The frame a canvas starts with: all of it. */
    fun whole(width: Int, height: Int): RectF = RectF(0f, 0f, width.toFloat(), height.toFloat())

    /** What a finger at ([x], [y]) takes hold of, within [reach] of an edge; null outside the frame. */
    fun grip(r: RectF, x: Float, y: Float, reach: Float): CropGrip? {
        if (x < r.left - reach || x > r.right + reach || y < r.top - reach || y > r.bottom + reach) return null
        // A small frame keeps a middle to move it by.
        val rx = minOf(reach, r.width() / 3)
        val ry = minOf(reach, r.height() / 3)
        val left = x < r.left + rx
        val right = !left && x > r.right - rx
        val top = y < r.top + ry
        val bottom = !top && y > r.bottom - ry
        return CropGrip.entries.first { it.left == left && it.top == top && it.right == right && it.bottom == bottom }
    }

    /**
     * [start] after [grip] was dragged by ([dx], [dy]), kept inside the canvas and no smaller
     * than [MIN]. A frame pulled to nearly a square ([ImageOps.nearSquare]) becomes one.
     */
    fun drag(start: RectF, grip: CropGrip, dx: Float, dy: Float, width: Int, height: Int): RectF {
        val w = width.toFloat()
        val h = height.toFloat()
        if (grip == CropGrip.MOVE) {
            val x = (start.left + dx).coerceIn(0f, w - start.width())
            val y = (start.top + dy).coerceIn(0f, h - start.height())
            return RectF(x, y, x + start.width(), y + start.height())
        }
        val r = RectF(start)
        if (grip.left) r.left = (start.left + dx).coerceIn(0f, start.right - MIN)
        if (grip.right) r.right = (start.right + dx).coerceIn(start.left + MIN, w)
        if (grip.top) r.top = (start.top + dy).coerceIn(0f, start.bottom - MIN)
        if (grip.bottom) r.bottom = (start.bottom + dy).coerceIn(start.top + MIN, h)
        if (!ImageOps.nearSquare(r.width(), r.height())) return r
        // Only what the finger holds moves; the shorter side wins at a corner, so it stays inside.
        val q = RectF(r)
        val across = grip.left || grip.right
        val down = grip.top || grip.bottom
        val side = if (across && down) minOf(r.width(), r.height()) else if (across) r.height() else r.width()
        if (across) { if (grip.left) q.left = q.right - side else q.right = q.left + side }
        if (down) { if (grip.top) q.top = q.bottom - side else q.bottom = q.top + side }
        // An edge that would have to leave the canvas stays where the finger put it.
        return if (q.left < 0f || q.top < 0f || q.right > w || q.bottom > h) r else q
    }
}

/** Reading and writing an image work's folder. */
object ImageDocIo {
    fun createBlank(project: Project, width: Int, height: Int) {
        save(project, width, height, listOf(Layer(ImageOps.blank(width, height, 0xFFF3F3F3.toInt()))))
    }

    /** A new work whose bottom layer is the photo. Returns null when it cannot be read. */
    fun createFromPhoto(context: Context, project: Project, uri: Uri): Unit? {
        val bitmap = ImageOps.load(context, uri) ?: return null
        save(project, bitmap.width, bitmap.height, listOf(Layer(bitmap)))
        return Unit
    }

    fun load(project: Project): Triple<Int, Int, List<Layer>>? = runCatching {
        val file = ProjectStore.json.decodeFromString<ImageFile>(project.json.readText())
        val layers = file.layers.map { lf ->
            val bmp = BitmapFactory.decodeFile(File(project.dir, lf.file).path)?.copy(Bitmap.Config.ARGB_8888, true)
                ?: ImageOps.blank(file.width, file.height)
            Layer(bmp, lf.visible, lf.opacity)
        }
        Triple(file.width, file.height, layers.ifEmpty { listOf(Layer(ImageOps.blank(file.width, file.height))) })
    }.getOrNull()

    fun save(project: Project, width: Int, height: Int, layers: List<Layer>) {
        val names = layers.indices.map { "layer$it.png" }
        layers.forEachIndexed { i, l ->
            File(project.dir, names[i]).outputStream().use { l.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // Layers that no longer exist.
        project.dir.listFiles().orEmpty()
            .filter { it.name.startsWith("layer") && it.name.endsWith(".png") && it.name !in names }
            .forEach { it.delete() }
        val file = ImageFile(width, height, layers.mapIndexed { i, l -> LayerFile(names[i], l.visible, l.opacity) })
        project.json.writeText(ProjectStore.json.encodeToString(ImageFile.serializer(), file))
        ProjectStore.saveThumb(project, ImageOps.flatten(width, height, layers))
    }

    /** The work drawn as one picture (for export and for movies). */
    fun render(project: Project): Bitmap? {
        val (w, h, layers) = load(project) ?: return null
        return ImageOps.flatten(w, h, layers)
    }
}
