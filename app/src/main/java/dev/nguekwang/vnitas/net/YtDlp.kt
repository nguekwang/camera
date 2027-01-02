package dev.nguekwang.vnitas.net

import android.content.Context
import androidx.core.content.edit
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.nguekwang.vnitas.core.UserError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/**
 * yt-dlp on the phone itself: Python, its JavaScript engine and FFmpeg are packed in the app
 * (youtubedl-android). No server and no other computer takes part.
 *
 * Sites change often and an old yt-dlp stops working, so the script is replaced by the newest
 * official release every [UPDATE_EVERY] and after a failure. It is only used when its SHA-256 is
 * the one of the release.
 */
class YtDlp(private val context: Context, private val http: OkHttpClient) {
    private val prefs = context.getSharedPreferences("net", Context.MODE_PRIVATE)
    private val starting = Mutex()

    private val script: File
        get() = File(File(File(context.noBackupFilesDir, YoutubeDL.baseName), YoutubeDL.ytdlpDirName), YoutubeDL.ytdlpBin)

    /** Unpacks it the first time (some seconds), then keeps the script new. */
    private suspend fun ready() = starting.withLock {
        withContext(Dispatchers.IO) {
            try {
                YoutubeDL.init(context)
                FFmpeg.init(context)
            } catch (e: Exception) {
                throw UserError("yt-dlp could not start: ${e.message}", e)
            } catch (e: LinkageError) {
                // A class of it is missing or broken in this build: this tab fails, not the app.
                throw UserError("yt-dlp could not start: ${e.cause?.message ?: e.message}", e)
            }
            if (System.currentTimeMillis() - prefs.getLong(CHECKED, 0) > UPDATE_EVERY) {
                // Without it the script already there is used, so a failure here stops nothing.
                try {
                    update()
                    prefs.edit { putLong(CHECKED, System.currentTimeMillis()) }
                } catch (_: IOException) {
                }
            }
        }
    }

    private fun update() {
        val want = get("$RELEASE/SHA2-256SUMS") { it.decodeToString() }.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }.firstOrNull { it.size == 2 && it[1] == "yt-dlp" }?.get(0)
            ?: throw IOException("No checksum for yt-dlp")
        if (script.exists() && sha256(script.readBytes()) == want) return
        val bytes = get("$RELEASE/yt-dlp") { it }
        if (sha256(bytes) != want) throw IOException("The checksum of yt-dlp does not match")
        val new = File(script.path + ".new")
        new.writeBytes(bytes)
        // In one step: a list or download running now keeps the file it opened.
        if (!new.renameTo(script)) throw IOException("yt-dlp could not be replaced")
    }

    private fun <T> get(url: String, read: (ByteArray) -> T): T =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            read(r.body.bytes())
        }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * Finds the channel's ID and the title from whatever was typed: a handle, an old address, the ID,
     * a playlist or a video. Nothing of the list itself is read.
     */
    suspend fun identify(source: NetSource): NetSource {
        val (id, title) = NetJson.about(
            run(YoutubeDLRequest(source.page).apply {
                addOption("--flat-playlist")
                addOption("--playlist-items", "0")
                addOption("--ignore-no-formats-error")
                addOption("--dump-single-json")
            }) {},
            source.isChannel,
        )
        val found = source.copy(channelId = id ?: source.channelId, title = title ?: source.title)
        if (found.isChannel && found.channelId == null) throw NetException("No channel ID for ${source.name}")
        return found
    }

    /** Channels, songs and other videos, and albums and playlists of YouTube that go by [name]. */
    suspend fun search(name: String): List<NetFound> = coroutineScope {
        val query = java.net.URLEncoder.encode(name, "UTF-8")
        // YouTube's own marks for "only channels", "only videos" and "only playlists".
        listOf("EgIQAg%3D%3D" to 6, "EgIQAQ%3D%3D" to 20, "EgIQAw%3D%3D" to 10).map { (only, most) ->
            async {
                NetJson.found(
                    run(YoutubeDLRequest("https://www.youtube.com/results?search_query=$query&sp=$only").apply {
                        addOption("--flat-playlist")
                        addOption("--playlist-items", "1:$most")
                        addOption("--print", NetJson.TEMPLATE)
                    }) {},
                )
            }
        }.awaitAll().flatten().distinctBy { it.source.same }
    }

    /** Everything in the list of [source], the newest first. A channel must have its ID ([identify]). */
    suspend fun list(source: NetSource): List<NetItem> = coroutineScope {
        // The uploads hold every kind in their true order, and only the other two lists tell which is which.
        val shorts = async { if (source.isChannel) read(source.tab(NetKind.SHORT), source).mapTo(HashSet()) { it.id } else emptySet() }
        val live = async { if (source.isChannel) read(source.tab(NetKind.LIVE), source).mapTo(HashSet()) { it.id } else emptySet() }
        read(source.uploads, source).map {
            it.copy(kind = when (it.id) { in shorts.await() -> NetKind.SHORT; in live.await() -> NetKind.LIVE; else -> NetKind.VIDEO })
        }
    }

    private suspend fun read(address: String, source: NetSource): List<NetItem> {
        val request = YoutubeDLRequest(address).apply {
            addOption("--flat-playlist")
            addOption("--extractor-args", "youtubetab:approximate_date")
            addOption("--print", NetJson.TEMPLATE)
        }
        val out = try {
            run(request) {}
        } catch (e: NetException) {
            // A channel that has never made any of a kind has no such tab, and with no uploads at all no such playlist.
            val none = e.message.orEmpty().let { it.contains(Regex("does not have an? \\w+ tab")) || source.isChannel && "playlist does not exist" in it }
            if (none) "" else throw e
        }
        return NetJson.items(out, source.name)
    }

    /**
     * Saves [url], or only its [part] (from 1) when it is not 0, into [dir] and gives the finished
     * file: MP4 up to 1080p, or only its sound as M4A. What is a sound file already stays as it is. Its title and artist are written into the file. A file begun before in
     * [dir] is continued.
     */
    suspend fun download(url: String, part: Int, audio: Boolean, dir: File, progress: (Float) -> Unit): File {
        dir.mkdirs()
        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            if (part > 0) addOption("--playlist-items", part)
            addOption("--no-mtime")
            addOption("--newline")
            addOption("--match-filters", "!is_live & !is_upcoming")
            addOption("--embed-metadata")
            if (audio) {
                addOption("-f", "ba[ext=m4a]/ba/b")
                addOption("-x")
                addOption("--audio-format", "$KEEP/m4a")
            } else {
                addOption("-f", "bv*+ba/b")
                addOption("-S", "res:1080")
                addOption("--merge-output-format", "mp4")
                addOption("--remux-video", "$KEEP/m4a>m4a/aac>m4a/ogg>ogg/mp4")
            }
            addOption("-o", "${dir.absolutePath}/$NAME.%(ext)s")
        }
        run(request, progress)
        return dir.listFiles().orEmpty().filter { it.name.startsWith("$NAME.") && it.extension !in setOf("part", "ytdl") }
            .maxByOrNull { it.length() } ?: throw NetException("Nothing to save")
    }

    private suspend fun run(request: YoutubeDLRequest, progress: (Float) -> Unit): String {
        ready()
        request.addOption("--ignore-config")
        val id = UUID.randomUUID().toString()
        return try {
            runInterruptible(Dispatchers.IO) {
                YoutubeDL.execute(request, id) { percent, _, _ -> if (percent >= 0) progress(percent / 100f) }.out
            }
        } catch (e: YoutubeDLException) {
            prefs.edit { remove(CHECKED) }
            throw NetException(reason(e.message.orEmpty()), e)
        } finally {
            YoutubeDL.destroyProcessById(id)
        }
    }

    companion object {
        private const val RELEASE = "https://github.com/yt-dlp/yt-dlp/releases/latest/download"
        private const val CHECKED = "ytdlp_checked_at"
        private const val UPDATE_EVERY = 24L * 60 * 60 * 1000
        private const val NAME = "media"

        /** yt-dlp's words for "a file of this kind stays this kind". */
        private const val KEEP = "mp3>mp3/flac>flac/wav>wav/opus>opus"

        /** yt-dlp's last error line without its mark, for the message on screen. */
        fun reason(err: String): String =
            err.lines().lastOrNull { it.startsWith("ERROR:") }?.removePrefix("ERROR:")?.trim()
                ?.substringBefore("; please report")?.take(200)
                ?: err.trim().lines().last().take(200).ifEmpty { "yt-dlp stopped" }
    }
}

/** yt-dlp could not do what was asked; its own words are shown. */
class NetException(message: String, cause: Throwable? = null) : UserError(message, cause)
