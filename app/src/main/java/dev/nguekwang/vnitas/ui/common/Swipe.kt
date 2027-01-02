package dev.nguekwang.vnitas.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.media3.common.Player
import dev.nguekwang.vnitas.playback.SeekTaps
import dev.nguekwang.vnitas.playback.seekBy
import kotlin.math.abs
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.ui.theme.DarkGray
import kotlin.math.roundToInt

/**
 * A row that asks to delete when it is swiped to the left (owner, 2027-01-01, like Gmail). The
 * row follows the finger over a #666666 band with the delete symbol; let go past the limit and
 * [onSwipe] runs (it asks first), otherwise the row goes back. Without [onSwipe] it is the row alone.
 */
@Composable
fun SwipeToDelete(onSwipe: (() -> Unit)?, content: @Composable () -> Unit) {
    if (onSwipe == null) return content()
    val swiped by rememberUpdatedState(onSwipe)
    var dx by remember { mutableFloatStateOf(0f) }
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    Box(Modifier.fillMaxWidth()) {
        if (dx < 0f) {
            Box(Modifier.matchParentSize().background(DarkGray), contentAlignment = Alignment.CenterEnd) {
                Icon(Icons.Filled.Delete, null, Modifier.padding(end = 24.dp))
            }
        }
        Box(
            Modifier
                .offset { IntOffset(dx.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { if (dx <= -limit) swiped(); dx = 0f },
                        onDragCancel = { dx = 0f },
                    ) { change, amount ->
                        change.consume()
                        dx = (dx + amount).coerceIn(-limit * 1.5f, 0f)
                    }
                },
        ) { content() }
    }
}

/**
 * A full screen that goes away when it is swiped down (owner, 2027-01-01): the music player and
 * the video player. It follows the finger; let go past the limit and [onSwipe] runs, with the
 * screen left where the finger let go so that its exit slide starts there. Otherwise it goes back
 * up. A drag that a part of the screen took (the time slider) is left to it; with [overViews] the
 * swipe is seen first, for a screen whose content is an Android view that takes every touch.
 */
@Composable
fun SwipeDownToClose(onSwipe: () -> Unit, overViews: Boolean = false, content: @Composable () -> Unit) {
    val swiped by rememberUpdatedState(onSwipe)
    var dy by remember { mutableFloatStateOf(0f) }
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    val pass = if (overViews) PointerEventPass.Initial else PointerEventPass.Main
    Box(
        Modifier
            .fillMaxSize()
            // Outside the offset, so the finger's moves are not measured against the moving screen.
            .pointerInput(pass) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
                    var total = Offset.Zero
                    var from: Float? = null
                    while (true) {
                        val event = awaitPointerEvent(pass)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        total += change.positionChange()
                        if (from == null) {
                            if (change.isConsumed || event.changes.size > 1) break
                            if (total.y > viewConfiguration.touchSlop && total.y > abs(total.x)) from = total.y
                        }
                        from?.let {
                            event.changes.forEach { c -> c.consume() }
                            dy = (total.y - it).coerceAtLeast(0f)
                        }
                    }
                    if (dy >= limit) swiped() else dy = 0f
                }
            }
            .offset { IntOffset(0, dy.roundToInt()) }
            .background(MaterialTheme.colorScheme.background),
    ) { content() }
}

/**
 * [SeekTaps] on a Compose screen (the music player): taps on its left and right half move
 * [player] in time. Taps that a symbol or the slider took are not counted.
 */
fun Modifier.seekTaps(player: () -> Player?): Modifier = pointerInput(Unit) {
    val taps = SeekTaps()
    awaitEachGesture {
        awaitFirstDown()
        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
        val ms = taps.tap(up.position.x >= size.width / 2f, up.uptimeMillis)
        if (ms != 0L) player()?.seekBy(ms)
    }
}
