package dev.nguekwang.vnitas.image

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.Options
import coil3.request.crossfade
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.Hash
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.MediaFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.FileOutputStream

/** Thumbnail model: Coil loads one of these for any file kind. */
data class Thumb(val file: MediaFile)

@UnstableApi
object Images {
    fun newLoader(context: Context, c: AppContainer): ImageLoader {
        val diskMb = runBlocking { c.settings.current().imageCacheMb }
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { c.mediaHttp }))
                add(ThumbKeyer())
                add(ThumbFetcher.Factory(c))
                if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.20).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(context.cacheDir, "image_cache"))
                    .maxSizeBytes(diskMb.toLong() * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .build()
    }

    fun key(file: MediaFile) = "${file.kind}:${file.fileId}:${file.path}"
}

@UnstableApi
class ThumbKeyer : Keyer<Thumb> {
    override fun key(data: Thumb, options: Options): String = Images.key(data.file)
}

/**
 * Photos: the B2 URL through the normal network fetcher (disk cached, so a
 * photo is downloaded once). Music: the saved album art. Video: one frame
 * read over HTTP Range by MediaMetadataRetriever, saved as a small JPEG.
 */
@UnstableApi
class ThumbFetcher(
    private val thumb: Thumb,
    private val options: Options,
    private val loader: ImageLoader,
    private val c: AppContainer,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val f = thumb.file
        return when (f.mediaKind) {
            MediaKind.IMAGE -> {
                val url = c.repository.playableUri(f)
                val mapped = loader.components.map(url, options)
                val (fetcher, _) = loader.components.newFetcher(mapped, options, loader) ?: return null
                fetcher.fetch()
            }
            MediaKind.AUDIO -> f.artPath?.let { fileResult(File(it)) } ?: throw NoThumbnailException()
            MediaKind.VIDEO -> fileResult(videoFrame(f))
            MediaKind.OTHER -> throw NoThumbnailException()
        }
    }

    private fun fileResult(file: File): FetchResult {
        if (!file.exists()) throw NoThumbnailException()
        return SourceFetchResult(
            source = ImageSource(file.toOkioPath(), FileSystem.SYSTEM),
            mimeType = "image/jpeg",
            dataSource = DataSource.DISK,
        )
    }

    private suspend fun videoFrame(f: MediaFile): File = withContext(Dispatchers.IO) {
        val name = Hash.sha1Hex("${f.fileId}:${f.path}") + ".jpg"
        val out = File(c.videoThumbDir, name)
        if (out.exists()) {
            // Marks it as just used, so that the limit below removes it last.
            out.setLastModified(System.currentTimeMillis())
            return@withContext out
        }
        val r = c.repository.openRetriever(f)
        try {
            val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val atUs = (minOf(10_000L, durMs / 10)) * 1000
            val bmp: Bitmap = (if (Build.VERSION.SDK_INT >= 27) {
                r.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480)
            } else {
                r.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { full ->
                    val scale = 480f / maxOf(full.width, full.height)
                    if (scale < 1f) Bitmap.createScaledBitmap(full, (full.width * scale).toInt(), (full.height * scale).toInt(), true) else full
                }
            }) ?: throw NoThumbnailException()
            val tmp = File(out.path + ".tmp")
            FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            tmp.renameTo(out)
            trimOldest(c.videoThumbDir, VIDEO_THUMBS_MAX_BYTES)
            out
        } finally {
            runCatching { r.release() }
        }
    }

    class Factory(private val c: AppContainer) : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbFetcher(data, options, imageLoader, c)
    }
}

/** Limit of the saved video thumbnails; a removed one is made again when it is shown next. */
private const val VIDEO_THUMBS_MAX_BYTES = 100L * 1024 * 1024

/** Deletes the JPEGs in [dir] that were used longest ago until the rest fit in [maxBytes]. */
internal fun trimOldest(dir: File, maxBytes: Long) {
    val files = dir.listFiles { f -> f.extension == "jpg" }.orEmpty().map { Triple(it, it.lastModified(), it.length()) }
    var total = files.sumOf { it.third }
    if (total <= maxBytes) return
    for ((file, _, size) in files.sortedBy { it.second }) {
        if (total <= maxBytes) return
        if (file.delete()) total -= size
    }
}

class NoThumbnailException : Exception("no thumbnail")
