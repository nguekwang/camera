package dev.nguekwang.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer

/**
 * Looks for QR codes and barcodes in camera frames with ZXing.
 * Every other frame is turned 90 degrees, so 1D barcodes are found
 * whichever way the phone is held.
 */
class CodeScanner(private val onFound: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader()
    private var frame = 0

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes[0]
            val w = image.width
            val h = image.height
            val luma = ByteArray(w * h)
            val buf = plane.buffer
            for (row in 0 until h) {
                buf.position(row * plane.rowStride)
                buf.get(luma, row * w, w)
            }
            val turn = frame++ % 2 == 1
            val source = if (turn) {
                PlanarYUVLuminanceSource(rotate(luma, w, h), h, w, 0, 0, h, w, false)
            } else {
                PlanarYUVLuminanceSource(luma, w, h, 0, 0, w, h, false)
            }
            val text = try {
                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
            } catch (e: ReaderException) {
                null
            } finally {
                reader.reset()
            }
            if (!text.isNullOrEmpty()) onFound(text)
        } finally {
            image.close()
        }
    }

    private fun rotate(src: ByteArray, w: Int, h: Int): ByteArray {
        val out = ByteArray(src.size)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = src[y * w + x]
        return out
    }
}
