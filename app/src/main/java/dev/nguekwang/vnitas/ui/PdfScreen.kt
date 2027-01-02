package dev.nguekwang.vnitas.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.ui.common.Notices
import dev.nguekwang.vnitas.ui.theme.DarkGray
import dev.nguekwang.vnitas.ui.theme.Ground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

fun pdfRoute(path: String) = "pdf?path=" + android.net.Uri.encode(path)

/**
 * The PDF viewer: the pages one under the other, as wide as the screen. Two fingers enlarge, one
 * finger moves. Back is the phone's back gesture. Android draws the pages; nothing leaves the app.
 */
@UnstableApi
@Composable
fun PdfScreen(a: Actions, path: String) {
    val pdf = remember(path) {
        runCatching { PdfRenderer(ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull()
    }
    // Android draws one page at a time.
    val one = remember(path) { Mutex() }
    DisposableEffect(pdf) { onDispose { runBlocking { one.withLock { pdf?.close() } } } }
    if (pdf == null) {
        // Not a PDF, or one that asks for a password.
        LaunchedEffect(path) {
            a.message(Notices.NO_PREVIEW)
            a.nav.popBackStack()
        }
        return Box(Modifier.fillMaxSize().background(Ground))
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Ground).systemBarsPadding()) {
        val width = constraints.maxWidth
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        var zoom by remember { mutableFloatStateOf(1f) }
        var shift by remember { mutableFloatStateOf(0f) }
        val fingers = rememberTransformableState { by, pan, _ ->
            zoom = (zoom * by).coerceIn(1f, 5f)
            val room = width * (zoom - 1) / 2
            shift = (shift + pan.x).coerceIn(-room, room)
            scope.launch { list.scrollBy(-pan.y / zoom) }
        }
        LazyColumn(
            Modifier.fillMaxSize().transformable(fingers, canPan = { zoom > 1f })
                .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift },
            state = list, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(pdf.pageCount) { i -> PdfPage(pdf, one, i, width) }
        }
    }
}

/** One page, drawn when it comes on screen; until then a frame of a sheet's shape holds its place. */
@Composable
private fun PdfPage(pdf: PdfRenderer, one: Mutex, index: Int, width: Int) {
    val page by produceState<Bitmap?>(null, pdf, index, width) {
        value = withContext(Dispatchers.IO) {
            one.withLock {
                runCatching {
                    pdf.openPage(index).use { p ->
                        // Sharper than the screen, so enlarging still reads; not so large that memory runs out.
                        val w = (width * 2).coerceAtMost(2400)
                        Bitmap.createBitmap(w, (w.toLong() * p.height / p.width).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                            // The page's own paper: a PDF is drawn on white.
                            it.eraseColor(Color.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }.getOrNull()
            }
        }
    }
    val shown = page
    val frame = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
    if (shown == null) Box(frame.aspectRatio(210f / 297f).background(DarkGray))
    else Image(shown.asImageBitmap(), null, frame.aspectRatio(shown.width.toFloat() / shown.height), contentScale = ContentScale.FillWidth)
}
