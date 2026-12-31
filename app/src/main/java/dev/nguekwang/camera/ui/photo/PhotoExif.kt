package dev.nguekwang.camera.ui.photo

import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.camera.AppContainer
import dev.nguekwang.camera.data.db.MediaFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Reads the shooting date from EXIF. Only the first 256 KB of the photo is
 * requested (HTTP Range), which is where JPEG/WebP keep EXIF.
 */
@UnstableApi
object PhotoExif {
    suspend fun takenAt(c: AppContainer, f: MediaFile): Long? = withContext(Dispatchers.IO) {
        try {
            val uri = c.repository.playableUri(f)
            val bytes = if (uri.startsWith("file:")) {
                File(java.net.URI(uri)).inputStream().use { readUpTo(it, 256 * 1024) }
            } else {
                val req = Request.Builder().url(uri).header("Range", "bytes=0-262143").build()
                c.mediaHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    readUpTo(resp.body.byteStream(), 256 * 1024)
                }
            }
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME) ?: return@withContext null
            val ms = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(raw)?.time ?: return@withContext null
            c.db.files().setTakenAt(f.path, ms)
            ms
        } catch (e: Exception) {
            null
        }
    }

    /** InputStream.readNBytes needs API 33; this works on API 26+. */
    private fun readUpTo(input: java.io.InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
