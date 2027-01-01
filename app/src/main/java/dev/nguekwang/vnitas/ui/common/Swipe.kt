package dev.nguekwang.vnitas.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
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
