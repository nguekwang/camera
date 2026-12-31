package dev.nguekwang.unitas.studio

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

/**
 * The preview of a document: Markdown turned into HTML (CommonMark with GitHub tables,
 * strikethrough and task lists), HTML as written, SVG as a picture. The phone's WebView draws it.
 *
 * The WebView reaches nothing: no network, no files, no content. Scripts run only in an HTML
 * file's own preview (it is the user's own page); Markdown and SVG previews run none.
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
@Composable
fun DocPreview(text: String, lang: DocLang, modifier: Modifier = Modifier) {
    val html = DocHtml.page(text, lang)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(0xFF333333.toInt())
                webViewClient = object : WebViewClient() {
                    // Links do not open anything: the preview stays a preview.
                    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true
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
            web.settings.javaScriptEnabled = lang == DocLang.HTML
            web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        },
    )
}
