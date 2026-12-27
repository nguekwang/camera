package dev.nguekwang.media.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nguekwang.media.playback.PlaybackRules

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
        PlaybackRules.BLOCKED_MESSAGE to Icons.Filled.BluetoothDisabled,
        PlaybackRules.PAUSED_MESSAGE to Icons.Filled.BluetoothDisabled,
    )

    fun iconFor(message: String): ImageVector? = icons[message]
}

@Composable
fun NoticeSnackbar(data: SnackbarData) {
    val message = data.visuals.message
    val icon = Notices.iconFor(message)
    Snackbar(Modifier.semantics { contentDescription = message }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null)
            } else {
                // The reason stays as text: the warning sign alone would not say how to fix it.
                Icon(Icons.Filled.Warning, null)
                Spacer(Modifier.width(10.dp))
                Text(message)
            }
        }
    }
}
