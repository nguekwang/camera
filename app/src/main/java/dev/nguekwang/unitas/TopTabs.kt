package dev.nguekwang.unitas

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
 * The app's four bottom tabs. They switch in place on the one screen ([MainActivity]).
 * fons: what is taken in from outside (camera, recorder, screen recording), the camera screen.
 * officina: what is made from scratch (the studio). horrea: the storage (the B2 library).
 * temperatio: every setting, the camera's folders included.
 */
enum class TopTab(val icon: ImageVector, val label: String, val route: String?) {
    FONS(Icons.Filled.MoveToInbox, "fons", null),
    OFFICINA(Icons.Filled.Brush, "officina", "studio"),
    HORREA(Icons.Filled.Warehouse, "horrea", "horrea"),
    TEMPERATIO(Icons.Filled.Settings, "temperatio", "temperatio"),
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
