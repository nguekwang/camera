package dev.nguekwang.vnitas

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The app's five bottom tabs. They switch in place on the one screen ([MainActivity]).
 * fons: what is taken in from outside (camera, recorder, screen recording), the camera screen.
 * indago (the hunt with nets, the search): what is looked for and brought in from the web.
 * officina: what is made from scratch (the studio). horrea: the storage (the B2 library).
 * temperatio: every setting, the camera's folders included.
 */
enum class Tab(val icon: ImageVector, val label: String, val route: String?) {
    FONS(Icons.Filled.MoveToInbox, "fons", null),
    INDAGO(Icons.Filled.TravelExplore, "indago", "indago"),
    OFFICINA(Icons.Filled.Brush, "officina", "studio"),
    HORREA(Icons.Filled.Warehouse, "horrea", "horrea"),
    TEMPERATIO(Icons.Filled.Settings, "temperatio", "temperatio"),
}

/** The bar of the tabs. There is one, in [MainActivity], under fons and the Compose screens alike. */
@Composable
fun TabsBar(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar {
        Tab.entries.forEach { t ->
            NavigationBarItem(
                selected = t == selected,
                onClick = { if (t != selected) onSelect(t) },
                icon = { Icon(t.icon, t.label) },
            )
        }
    }
}
