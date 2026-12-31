package dev.nguekwang.camera

import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The app's four bottom tabs, the same on the camera screen and in Promus.
 * fons: what is taken in from outside (camera, recorder, screen recording), the camera screen.
 * officina: what is made from scratch (Promus's studio). horrea: the storage (Promus's library).
 * Settings: Promus's settings, the camera's folders included.
 */
enum class TopTab(val icon: ImageVector, val label: String, val route: String?) {
    FONS(Icons.Filled.MoveToInbox, "fons", null),
    OFFICINA(Icons.Filled.Brush, "officina", "studio"),
    HORREA(Icons.Filled.Warehouse, "horrea", "horrea"),
    SETTINGS(Icons.Filled.Settings, "Settings", "settings");

    companion object {
        /** Extra on the intent that opens Promus: the name of the tab to show. */
        const val EXTRA = "top_tab"

        /**
         * Shows [tab] from [from]. fons is the camera activity, the root of the task, so going
         * there closes Promus above it; the other tabs open Promus on that tab.
         */
        fun open(from: Activity, tab: TopTab) {
            val intent = if (tab == FONS) {
                Intent(from, MainActivity::class.java)
            } else {
                Intent(from, dev.nguekwang.media.MainActivity::class.java)
                    .putExtra(EXTRA, tab.name)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            from.startActivity(intent)
            // Tabs switch in place, without the sliding of a new screen.
            if (Build.VERSION.SDK_INT >= 34) {
                from.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                from.overridePendingTransition(0, 0)
            }
        }
    }
}

@Composable
fun TopTabsBar(
    selected: TopTab,
    onSelect: (TopTab) -> Unit,
    windowInsets: WindowInsets = NavigationBarDefaults.windowInsets,
) {
    NavigationBar(windowInsets = windowInsets) {
        TopTab.entries.forEach { t ->
            NavigationBarItem(
                selected = t == selected,
                onClick = { if (t != selected) onSelect(t) },
                icon = { Icon(t.icon, t.label) },
            )
        }
    }
}
