package dev.nguekwang.vnitas.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import dev.nguekwang.vnitas.data.db.SortOrder

/** The icon shown for each sort order (A to Z, newest, oldest, largest, smallest). */
val SortOrder.icon: ImageVector
    get() = when (this) {
        SortOrder.NAME -> Icons.Filled.SortByAlpha
        SortOrder.NEWEST -> Icons.Filled.Update
        SortOrder.OLDEST -> Icons.Filled.History
        SortOrder.LARGEST -> Icons.Filled.Expand
        SortOrder.SMALLEST -> Icons.Filled.Compress
    }

/** The icon for where audio is going (Bluetooth, speaker, wired, other, unknown). */
val dev.nguekwang.vnitas.playback.OutputRoute.icon: ImageVector
    get() = when (this) {
        dev.nguekwang.vnitas.playback.OutputRoute.BLUETOOTH -> Icons.Filled.Bluetooth
        dev.nguekwang.vnitas.playback.OutputRoute.SPEAKER -> Icons.Filled.Speaker
        dev.nguekwang.vnitas.playback.OutputRoute.WIRED -> Icons.Filled.Headphones
        dev.nguekwang.vnitas.playback.OutputRoute.OTHER -> Icons.Filled.SettingsInputComponent
        dev.nguekwang.vnitas.playback.OutputRoute.UNKNOWN -> Icons.Filled.QuestionMark
    }
