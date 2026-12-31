package dev.nguekwang.unitas

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions

/**
 * Reads the text in a photo of a page or a screen with Google ML Kit text
 * recognition. The Japanese model (which also reads Latin letters) is packed
 * in the app, so it works offline and the picture never leaves the phone.
 */
object DocumentReader {
    private val recognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }

    /** Calls [done] on the main thread with the text found (empty if none), or null if reading failed. */
    fun read(context: Context, picture: Uri, done: (String?) -> Unit) {
        val image = try {
            // fromFilePath turns the picture upright from its EXIF orientation.
            InputImage.fromFilePath(context, picture)
        } catch (e: Exception) {
            return done(null)
        }
        recognizer.process(image)
            .addOnSuccessListener { done(tidy(it.text)) }
            .addOnFailureListener { done(null) }
    }

    /**
     * The text with the contents of the QR codes and barcodes after it, one per line, after an
     * empty line. This is what the .txt holds and what the copy button copies.
     */
    fun withCodes(text: String, codes: List<PageItem>): String {
        val lines = codes.map { it.text }
        return when {
            lines.isEmpty() -> text
            text.isEmpty() -> lines.joinToString("\n")
            else -> text + "\n\n" + lines.joinToString("\n")
        }
    }

    /** Trims each line and drops empty lines at the start and the end. */
    fun tidy(text: String): String =
        text.lines().joinToString("\n") { it.trim() }.trim('\n')
}
