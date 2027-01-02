package dev.nguekwang.vnitas.studio

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.core.MediaKind
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

/**
 * The preview of a document: Markdown turned into HTML (CommonMark with GitHub tables,
 * strikethrough and task lists), HTML as written, SVG as a picture. The phone's WebView draws it.
 *
 * The WebView reaches nothing by itself: no network, no files, no content. The pictures and video
 * frames the document names come from the app ([DocMedia]), which answers for the made-up host
 * [HOST]; a touch on one opens the app's own viewer. Scripts run only in an HTML file's own preview
 * (it is the user's own page); Markdown and SVG previews run none.
 */
object DocHtml {
    private val extensions = listOf(TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create())
    private val parser = Parser.builder().extensions(extensions).build()
    // Raw HTML inside Markdown is kept, as GitHub and Markor show it; scripts are off in that preview.
    private val renderer = HtmlRenderer.builder().extensions(extensions).build()

    fun markdown(md: String): String = renderer.render(parser.parse(md))

    /** The page shown for [text] of [lang]. */
    fun page(text: String, lang: DocLang): String = when (lang) {
        DocLang.HTML -> text
        DocLang.SVG -> wrap("<div class=\"svg\">$text</div>")
        else -> wrap(markdown(text))
    }

    /** Never a real host (".invalid" is reserved for that): only [DocMedia] answers for it. */
    const val HOST = "media.invalid"
    private const val PICTURE = "https://$HOST/picture?a="
    private const val OPEN = "https://$HOST/open?a="

    private val TAG = Regex("<video\\b[^>]*>(?:[\\s\\S]*?</video\\s*>)?|<img\\b[^>]*>|<image\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val SRC = Regex("(?<![\\w:-])(?:src|(?:xlink:)?href)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE)

    // ▶ on a round #333333 ground in the middle of a video's frame.
    private const val PLAY = "<svg viewBox=\"0 0 48 48\" width=\"48\" height=\"48\" style=\"position:absolute;left:50%;top:50%;margin:-24px 0 0 -24px\">" +
        "<circle cx=\"24\" cy=\"24\" r=\"24\" fill=\"#333333\"/><path d=\"M19 14v20l16-10z\" fill=\"#F3F3F3\"/></svg>"

    /**
     * [html] with every picture and video that [address] knows (from its src to a full address)
     * shown by [DocMedia]: a picture as it is, a video as one frame with ▶ on it.
     */
    fun media(html: String, address: (String) -> String?): String = TAG.replace(html) { m ->
        val tag = m.value
        val src = SRC.findAll(tag).firstOrNull { it.src().let(address) != null } ?: return@replace tag
        val full = address(src.src())!!
        val a = java.net.URLEncoder.encode(full, "UTF-8")
        val open = "<a href=\"$OPEN$a\">"
        when {
            tag.startsWith("<image", ignoreCase = true) -> tag.replaceRange(src.range, "href=\"$PICTURE$a\"")
            MediaAddress.kind(full) == MediaKind.VIDEO ->
                "$open<span style=\"position:relative;display:inline-block;min-width:96px;min-height:64px;background:#666666\">" +
                    "<img src=\"$PICTURE$a\" alt=\"\" style=\"display:block;max-width:100%\">$PLAY</span></a>"
            else -> open + tag.replaceRange(src.range, "src=\"$PICTURE$a\"") + "</a>"
        }
    }

    private fun MatchResult.src() = groupValues[1].ifEmpty { groupValues[2] }

    /** The address in a [HOST] link made by [media], of a picture to draw or a file to open. */
    fun addressOf(url: Uri, open: Boolean): String? =
        if (url.host == HOST && url.path == (if (open) "/open" else "/picture")) url.getQueryParameter("a") else null

    // The app's three colors: ground #333333, #666666 for fills and lines, #F3F3F3 for text.
    private const val STYLE = """
        html,body{background:#333333;color:#F3F3F3;margin:0}
        body{padding:16px;font-family:"Noto Sans",sans-serif;font-size:16px;line-height:1.6;word-wrap:break-word}
        a{color:#F3F3F3}
        h1,h2{border-bottom:1px solid #666666;padding-bottom:.2em}
        code,pre{font-family:monospace;background:#666666;border-radius:4px}
        code{padding:.1em .3em}
        pre{padding:12px;overflow-x:auto}
        pre code{padding:0;background:none}
        blockquote{margin:0;padding-left:12px;border-left:4px solid #666666}
        table{border-collapse:collapse}
        th,td{border:1px solid #666666;padding:4px 8px}
        hr{border:0;border-top:1px solid #666666}
        img,svg{max-width:100%;height:auto}
        .svg{display:flex;justify-content:center}
        li:has(> input[type=checkbox]){list-style:none}
    """

    private fun wrap(body: String) =
        "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<style>$STYLE</style></head><body>$body</body></html>"
}

@SuppressLint("SetJavaScriptEnabled")
@UnstableApi
@Composable
fun DocPreview(text: String, lang: DocLang, media: DocMedia, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val html = remember(text, lang, media) { media.page(DocHtml.page(text, lang)) }
    val open by rememberUpdatedState(onOpen)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(0xFF333333.toInt())
                webViewClient = object : WebViewClient() {
                    // Links do not open anything: the preview stays a preview. Only a touch on one of
                    // the document's own pictures or videos opens it, in the app's viewer.
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (request.hasGesture()) DocHtml.addressOf(request.url, open = true)?.let { open(it) }
                        return true
                    }

                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        if (request.url.host != DocHtml.HOST) return null
                        return DocHtml.addressOf(request.url, open = false)?.let(media::picture)
                            ?: WebResourceResponse("text/plain", null, 404, "Not Found", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                    }
                }
                settings.apply {
                    blockNetworkLoads = true
                    allowFileAccess = false
                    allowContentAccess = false
                    javaScriptEnabled = false
                    builtInZoomControls = true
                    displayZoomControls = false
                }
            }
        },
        update = { web ->
            // Drawn again only for a new text, so that the place scrolled to stays.
            if (web.tag == html) return@AndroidView
            web.tag = html
            web.settings.javaScriptEnabled = lang == DocLang.HTML
            web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        },
    )
}
