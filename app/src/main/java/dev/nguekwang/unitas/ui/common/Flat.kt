package dev.nguekwang.unitas.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nguekwang.unitas.ui.theme.DarkGray

/**
 * No shadows anywhere (AGENTS.md). Material lifts menus and the add button off the screen with a
 * shadow; these are the app's one menu and one add button, drawn flat. A menu sits on the same
 * ground as the screen, so a #666666 outline marks its edge, as for dialogs (AppAlertDialog).
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = DropdownMenu(
    expanded = expanded,
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    border = BorderStroke(1.dp, DarkGray),
    content = content,
)

@Composable
fun AppFab(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
        content = content,
    )
