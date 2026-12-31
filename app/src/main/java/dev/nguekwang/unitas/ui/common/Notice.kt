package dev.nguekwang.unitas.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nguekwang.unitas.playback.PlaybackRules

/**
 * Short notices drawn as icons. A notice is a plain string so the playback
 * service and workers can post it; known strings become an icon, anything
 * else is a failure reason and shows as the warning sign plus the reason.
 */
object Notices {
    const val NO_PREVIEW = "This file cannot be previewed"
    const val CONNECTING = "Connecting to the playback service"

    private val icons: Map<String, ImageVector> = mapOf(
        NO_PREVIEW to Icons.Filled.VisibilityOff,
        CONNECTING to Icons.Filled.HourglassEmpty,
        PlaybackRules.PAUSED_MESSAGE to Icons.Filled.BluetoothDisabled,
    )

    fun iconFor(message: String): ImageVector? = icons[message]
}

@Composable
fun NoticeSnackbar(data: SnackbarData) {
    val message = data.visuals.message
    val icon = Notices.iconFor(message)
    // Not Material's Snackbar: it always draws a shadow (AGENTS.md: no shadows). Same place,
    // shape and colors (#666666 fill, #F3F3F3 symbol), flat.
    Surface(
        Modifier.padding(12.dp).semantics { contentDescription = message },
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        // A sentence starts at the left; a symbol alone or a short label is centered (AGENTS.md).
        val sentence = icon == null && dev.nguekwang.unitas.isSentence(message)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = if (sentence) Arrangement.Start else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null)
            } else if (message == "\u26A0") {
                // The warning sign alone: drawn once, not as a symbol and the same sign in text.
                Icon(Icons.Filled.Warning, null)
            } else {
                // The reason stays as text: the warning sign alone would not say how to fix it.
                Icon(Icons.Filled.Warning, null)
                Spacer(Modifier.width(10.dp))
                Text(message)
            }
        }
    }
}
