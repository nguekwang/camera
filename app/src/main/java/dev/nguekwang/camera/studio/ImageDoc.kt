package dev.nguekwang.camera.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.serialization.Serializable
import java.io.File

/** What project.json of an image holds. Layers are PNG files next to it, bottom first. */
@Serializable
data class ImageFile(val width: Int, val height: Int, val layers: List<LayerFile>)

@Serializable
data class LayerFile(val file: String, val visible: Boolean = true, val opacity: Float = 1f)

/** One layer while editing. [bitmap] is drawn on directly. */
class Layer(var bitmap: Bitmap, var visible: Boolean = true, var opacity: Float = 1f) {
    fun copy() = Layer(bitmap.copy(Bitmap.Config.ARGB_8888, true), visible, opacity)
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

    /** A copy of [src] moved by ([dx], [dy]); what moves out is lost. */
    fun shift(src: Bitmap, dx: Int, dy: Int): Bitmap {
        val out = blank(src.width, src.height)
        Canvas(out).drawBitmap(src, dx.toFloat(), dy.toFloat(), null)
        return out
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

/** Reading and writing an image work's folder. */
object ImageDocIo {
    fun createBlank(project: Project, width: Int, height: Int) {
        save(project, width, height, listOf(Layer(ImageOps.blank(width, height, android.graphics.Color.WHITE))))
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
