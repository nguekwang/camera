package dev.nguekwang.vnitas.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.ui.theme.DarkGray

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

/**
 * The app's one menu entry: its symbol or value in the middle across and down (AGENTS.md: center
 * content both ways). Material's leadingIcon and trailingIcon slots push content to an edge, so
 * they are not used. The chosen entry wears the shared pill in #666666 instead of a check mark
 * at the right edge, which would pull the entry off center.
 */
@Composable
fun AppMenuItem(
    onClick: () -> Unit,
    selected: Boolean = false,
    content: @Composable () -> Unit,
) = DropdownMenuItem(
    text = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                (if (selected) Modifier.background(DarkGray, RoundedCornerShape(50)) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) { content() }
        }
    },
    onClick = onClick,
)

@Composable
fun AppFab(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        // A full circle (owner, 2027-01-01), not Material's rounded square.
        shape = RoundedCornerShape(50),
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
        content = content,
    )
