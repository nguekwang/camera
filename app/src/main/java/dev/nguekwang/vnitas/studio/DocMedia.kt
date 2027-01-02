package dev.nguekwang.vnitas.studio

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.media3.common.util.UnstableApi
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.Hash
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.data.local.LocalMedia
import dev.nguekwang.vnitas.image.Thumb
import dev.nguekwang.vnitas.ui.files.Place
import dev.nguekwang.vnitas.ui.roots.Roots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Pictures and videos in a document are written as addresses, never copied into it:
 *   remote://a/b.jpg            on B2
 *   local:///storage/.../b.jpg  on this phone (the absolute path, so a new local:// root changes nothing)
 *   git://owner/repo/a/b.png    in a repository, on its default branch
 *   ../a/b.png                  in the document's own repository, which GitHub shows too
 */
object MediaAddress {
    val KINDS = setOf(MediaKind.IMAGE, MediaKind.VIDEO)
    private val SCHEMES = listOf(Roots.REMOTE, Roots.LOCAL, Roots.GIT)

    /** The address to write for the file at [path] of [place] into the document linked to [link]. */
    fun of(place: Place, path: String, link: DocLink?): String = when (place) {
        is Place.Git -> if (link != null && link.repo == place.repo && link.base == place.branch) relative(link.path, path) else "${Roots.GIT}://${place.repo}/${escape(path)}"
        is Place.Local -> "${Roots.LOCAL}://${escape(path)}"
        else -> "${Roots.REMOTE}://${escape(path)}"
    }

    /** [src] as written in the document, as a full address; null when the app does not show it (the web, other files). */
    fun absolute(src: String, link: DocLink?): String? {
        val s = src.replace("&amp;", "&").trim()
        val full = when {
            SCHEMES.any { s.startsWith("$it://") } -> s
            link == null || s.isEmpty() || s.startsWith("//") || s.startsWith("#") || Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(s) -> return null
            else -> {
                val from = if (s.startsWith("/")) emptyList() else link.path.split('/').dropLast(1)
                val out = ArrayList(from)
                for (part in s.substringBefore('?').substringBefore('#').split('/')) when (part) {
                    "", "." -> {}
                    ".." -> if (out.isEmpty()) return null else out.removeAt(out.size - 1)
                    else -> out += Uri.decode(part)
                }
                "${Roots.GIT}://${link.repo}/" + escape(out.joinToString("/"))
            }
        }
        return full.takeIf { kind(it) in KINDS }
    }

    fun kind(address: String): MediaKind = MediaTypes.kindOf(Uri.decode(address))

    /** What is written into the document for [address], called [name]. Videos have no Markdown mark, so they are HTML there too. */
    fun snippet(lang: DocLang, address: String, name: String): String = when {
        lang == DocLang.SVG -> "<image href=\"$address\" width=\"100%\"/>"
        kind(address) == MediaKind.VIDEO -> "<video src=\"$address\" controls></video>"
        lang == DocLang.HTML -> "<img src=\"$address\" alt=\"${name.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")}\">"
        else -> "![${name.replace(Regex("([\\\\\\[\\]])"), "\\\\$1")}]($address)"
    }

    private fun relative(doc: String, target: String): String {
        val from = doc.split('/').dropLast(1)
        val to = target.split('/')
        val same = from.zip(to.dropLast(1)).takeWhile { (a, b) -> a == b }.size
        val path = List(from.size - same) { ".." } + to.drop(same).map(::escape)
        // "a:b.png" alone would read as a scheme.
        return path.joinToString("/").let { if (':' in it.substringBefore('/')) "./$it" else it }
    }

    /** Escapes only what ends or breaks an address in Markdown and HTML, so that names stay readable. */
    private fun escape(path: String): String = buildString {
        for (ch in path) if (ch <= ' ' || ch in "%()<>\"'&?#\\*_`[]") append("%%%02X".format(ch.code)) else append(ch)
    }
}

/** Reads the pictures and videos a document shows, for its preview. */
@UnstableApi
class DocMedia(private val context: Context, private val c: AppContainer, private val link: DocLink?) {

    /** [html] with its pictures and videos pointed at this class: see [DocHtml.media]. */
    fun page(html: String): String = DocHtml.media(html) { MediaAddress.absolute(it, link) }

    /** The file at [address], as the app's own viewers open it; null when it is not there. */
    suspend fun file(address: String): MediaFile? {
        if (MediaAddress.kind(address) !in MediaAddress.KINDS) return null
        val path = Uri.decode(address.substringAfter("://"))
        return when (address.substringBefore("://")) {
            Roots.REMOTE -> c.repository.get(path).takeIf { !LocalMedia.isLocal(path) }
            Roots.LOCAL -> c.repository.get(path).takeIf { LocalMedia.isLocal(path) }
            Roots.GIT -> fromGitHub(path)
            else -> null
        }
    }

    /** A repository's file, kept in the cache for an hour (longer when GitHub cannot be reached). */
    private suspend fun fromGitHub(path: String): MediaFile? = withContext(Dispatchers.IO) {
        val parts = path.split('/', limit = 3)
        if (parts.size < 3) return@withContext null
        val repo = "${parts[0]}/${parts[1]}"
        // A folder of its own, so that the viewers find no other file beside it.
        val kept = File(context.cacheDir, "git/${Hash.sha1Hex(path)}/${MediaTypes.nameOf(path)}")
        if (!kept.isFile || System.currentTimeMillis() - kept.lastModified() > 3_600_000) {
            val there = try {
                c.github.download(repo, parts[2], kept, link?.takeIf { it.repo == repo }?.base)
            } catch (e: dev.nguekwang.vnitas.core.UserError) {
                if (!kept.isFile) throw e
                true
            }
            if (!there) return@withContext null
        }
        LocalMedia.get(kept.absolutePath)
    }

    /**
     * The picture at [address], or a frame of the video, no larger than a screen needs. Every
     * format the app shows works here (HEIC too), and B2 is read with the app's own sign-in.
     * Blocks: called on the WebView's own thread. Null when there is none.
     */
    fun picture(address: String): WebResourceResponse? = runCatching {
        runBlocking {
            val file = file(address) ?: return@runBlocking null
            val request = ImageRequest.Builder(context).data(Thumb(file)).size(1440, 1440).precision(Precision.INEXACT).allowHardware(false).build()
            val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return@runBlocking null
            val out = ByteArrayOutputStream()
            val png = bitmap.hasAlpha()
            bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, out)
            WebResourceResponse(if (png) "image/png" else "image/jpeg", null, ByteArrayInputStream(out.toByteArray()))
        }
    }.getOrNull()
}
