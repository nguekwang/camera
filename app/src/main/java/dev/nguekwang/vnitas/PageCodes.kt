package dev.nguekwang.vnitas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.ReaderException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader

/**
 * Something found on a page besides its text: a QR code (or another square code), a barcode, or a
 * web address written in the text. [open] is the address to open in the browser, if there is one.
 */
data class PageItem(val kind: Kind, val text: String) {
    enum class Kind { QR, BARCODE, LINK }

    val open: Uri? get() = PageCodes.webAddress(text)
}

/**
 * Finds the QR codes and barcodes in a still picture (ZXing, on the phone) and the web addresses
 * in the text read from it. Every code on the page is found, not only the first.
 */
object PageCodes {
    /** The picture is made smaller to at most this many pixels on its long side before it is read. */
    private const val LONG_SIDE = 2048

    private val SQUARE = setOf(
        BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC,
        BarcodeFormat.PDF_417, BarcodeFormat.MAXICODE,
    )

    /** QR codes and barcodes in the picture, in the order found, each once. Empty if none or if it cannot be read. */
    fun codes(context: Context, picture: Uri): List<PageItem> {
        val bitmap = load(context, picture) ?: return emptyList()
        // Barcodes are read along their lines, so the picture is also tried turned 90 degrees.
        val turned = Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(90f) }, false,
        )
        val found = LinkedHashMap<String, PageItem>()
        for (b in listOf(bitmap, turned)) {
            for (item in decode(b)) found.putIfAbsent(item.text, item)
        }
        return found.values.toList()
    }

    private fun decode(bitmap: Bitmap): List<PageItem> {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val reader = GenericMultipleBarcodeReader(MultiFormatReader())
        val results = try {
            reader.decodeMultiple(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true))
        } catch (e: ReaderException) {
            return emptyList()
        }
        return results.mapNotNull { r ->
            val text = r.text?.trim().orEmpty()
            if (text.isEmpty()) null
            else PageItem(if (r.barcodeFormat in SQUARE) PageItem.Kind.QR else PageItem.Kind.BARCODE, text)
        }
    }

    private fun load(context: Context, picture: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(picture)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > LONG_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(picture)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        null
    }

    // Web addresses

    /** A run of characters that can be part of a web address (no spaces, no Japanese, no brackets). */
    private val CANDIDATE = Regex("""[A-Za-z0-9][A-Za-z0-9\-._~:/?#\[\]@!$&'*+,;=%]*""")
    private val HOST = Regex("""^(?:[A-Za-z0-9](?:[A-Za-z0-9\-]*[A-Za-z0-9])?\.)+[A-Za-z]{2,24}$""")

    /** The web addresses written in [text], in order, each once. "www.x.jp" and "x.co.jp/a" count; "x.jp" alone does not. */
    fun links(text: String): List<String> {
        val out = LinkedHashSet<String>()
        for (m in CANDIDATE.findAll(text)) {
            val s = m.value.trimEnd('.', ',', ';', ':', '!', '?', '\'', ')', ']')
            if (webAddress(s) != null) out += s
        }
        return out.toList()
    }

    /**
     * The address to open for [text], or null if it is not a web address. With http:// or https:// it
     * is used as it is; without, it needs "www." or a path (x.jp/a), and https:// is put in front.
     */
    fun webAddress(text: String): Uri? {
        val s = text.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        val lower = s.lowercase()
        val hasScheme = lower.startsWith("http://") || lower.startsWith("https://")
        val rest = if (hasScheme) s.substringAfter("://") else s
        val host = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        if (!HOST.matches(host)) return null
        if (!hasScheme && !host.lowercase().startsWith("www.") && !rest.contains('/')) return null
        return Uri.parse(if (hasScheme) s else "https://$s")
    }
}
