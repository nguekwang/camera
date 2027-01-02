package dev.nguekwang.vnitas.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import dev.nguekwang.vnitas.dialogHost
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.image.Thumb

fun MediaKind.icon(): ImageVector = when (this) {
    MediaKind.VIDEO -> Icons.Filled.Videocam
    MediaKind.AUDIO -> Icons.Filled.MusicNote
    MediaKind.IMAGE -> Icons.Filled.Image
    MediaKind.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile
}

@Composable
fun Thumbnail(file: MediaFile, modifier: Modifier = Modifier, size: Dp = 48.dp, corner: Dp = 8.dp) {
    ThumbBox(if (file.mediaKind == MediaKind.OTHER) null else Thumb(file), file.mediaKind.icon(), modifier, size, corner)
}

/** A rounded square with the picture of [model] cropped into it, or [icon] while there is none. */
@Composable
fun ThumbBox(model: Any?, icon: ImageVector, modifier: Modifier = Modifier, size: Dp = 48.dp, corner: Dp = 8.dp) {
    Box(
        modifier.then(if (size != Dp.Unspecified) Modifier.size(size) else Modifier).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (model == null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            SubcomposeAsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
                loading = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) },
            )
        }
    }
}

@Composable
fun FileRow(
    file: MediaFile,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    downloaded: Boolean = false,
    progress: Float? = null,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    checked: Boolean? = null,
    onSwipe: (() -> Unit)? = null,
) = SwipeToDelete(onSwipe) { FileRowBody(file, onClick, onLongClick, selected, downloaded, progress, subtitle, trailing, checked) }

@Composable
private fun FileRowBody(
    file: MediaFile,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selected: Boolean,
    downloaded: Boolean,
    progress: Float?,
    subtitle: String?,
    trailing: @Composable (() -> Unit)?,
    checked: Boolean?,
) {
    ListRow(
        title = file.displayTitle,
        subtitle = subtitle ?: "${Format.size(file.size)}  ${Format.date(file.modified)}",
        onClick = onClick,
        onLongClick = onLongClick,
        selected = selected,
        checked = checked,
        leading = {
            Thumbnail(file)
            RowProgress(progress)
        },
    ) {
        if (downloaded) Icon(Icons.Filled.DownloadDone, "Downloaded", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
        trailing?.invoke()
    }
}

/** How far the file of a row was played, along the bottom of its 48 dp picture; nothing when it was not. */
@Composable
fun androidx.compose.foundation.layout.BoxScope.RowProgress(progress: Float?) {
    if (progress != null) ProgressLine(progress, Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).width(42.dp))
}

/**
 * The one list row of the file lists: a 48 dp picture on the left (a check mark on it when
 * [selected]), the name and a small grey line under it, then [trailing]. [quiet] drops the
 * press ripple and the vibration on a long press. While a selection is open ([checked] is not
 * null), every row shows its check box on the left (owner, 2027-01-01).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    quiet: Boolean = false,
    checked: Boolean? = null,
    leading: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val click = if (quiet) {
        Modifier.combinedClickable(interactionSource = null, indication = null, hapticFeedbackEnabled = false, onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (checked != null) androidx.compose.material3.Checkbox(checked, onCheckedChange = { onClick() }, Modifier.padding(start = 8.dp))
      Row(
        Modifier
            .weight(1f)
            // Round corners on the selected row's #666666 box too (AGENTS.md).
            .clip(MaterialTheme.shapes.extraSmall)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .then(click)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box {
            leading()
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.align(Alignment.TopEnd).size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing()
      }
    }
}

/** A one-line settings field with a symbol in front; [secret] hides what is typed. Spaces are dropped. */
@Composable
fun KeyField(value: String, onValueChange: (String) -> Unit, icon: ImageVector, label: String, placeholder: String, secret: Boolean = false) {
    androidx.compose.material3.OutlinedTextField(
        value = value, onValueChange = { onValueChange(it.trim()) }, singleLine = true,
        // Centered (AGENTS.md); the empty right end is as wide as the symbol, so it is the middle of the field.
        leadingIcon = { Icon(icon, label) }, trailingIcon = { Spacer(Modifier.size(24.dp)) },
        placeholder = { Text(placeholder, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = if (secret) androidx.compose.ui.text.input.KeyboardType.Password else androidx.compose.ui.text.input.KeyboardType.Ascii,
            autoCorrectEnabled = false,
        ),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

/**
 * The one folder row of every folder list (the top folders, B2, GitHub): its symbol and its name.
 * Folder names are the user's own data, so they stay as text.
 */
@Composable
fun FolderRow(name: String, onClick: () -> Unit, icon: ImageVector = Icons.Filled.Folder, dim: Boolean = false) {
    androidx.compose.material3.ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, null, tint = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface) },
        headlineContent = {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        },
    )
}

/** The folder shown on the left of a [ToolRow]: its path from the top ("/remote/b2/..."), cut at the start when long. */
@Composable
fun PathTitle(path: String) {
    // A name, so centered (AGENTS.md).
    Text(path, maxLines = 1, overflow = TextOverflow.StartEllipsis, style = MaterialTheme.typography.bodyMedium,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

/** An empty screen: one large icon, and an optional icon button under it. */
@Composable
fun EmptyState(icon: ImageVector = Icons.Filled.Inbox, action: Pair<ImageVector, () -> Unit>? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
        if (action != null) {
            Spacer(Modifier.padding(8.dp))
            OutlinedButton(onClick = action.second) { Icon(action.first, null) }
        }
    }
}

/** The one line of the app: 1dp, round ends (a half circle at each end), drawn across [modifier]'s width. */
@Composable
fun RuleLine(color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.height(1.dp)) {
        val r = size.height / 2
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(r, r),
            end = androidx.compose.ui.geometry.Offset(size.width - r, r),
            strokeWidth = size.height,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/**
 * Where you are among [count] items, like the bars at the top of a story: the screen's width is
 * split into [count] equal pieces of [RuleLine], those up to [index] in #F3F3F3, the rest in #666666.
 * It takes the place of a "3 / 10" count.
 */
@Composable
fun StepBar(count: Int, index: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            RuleLine(
                if (i <= index) dev.nguekwang.vnitas.ui.theme.LightGray else dev.nguekwang.vnitas.ui.theme.DarkGray,
                Modifier.weight(1f),
            )
        }
    }
}

/**
 * How much of something there is, in one row centered vertically: the current value on the left
 * (light), [ProgressLine] in the middle, the whole on the right (bold). Used for playback, storage
 * and downloads in place of a "used / total" count.
 */
@Composable
fun ValueBar(current: String, max: String, fraction: Float, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(current, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Light, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        ProgressLine(fraction, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(max, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** How far a video or song was played, like a resume bar: #F3F3F3 over #666666, round ends. */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(3.dp)) {
        val r = size.height / 2
        val y = r
        drawLine(dev.nguekwang.vnitas.ui.theme.DarkGray, androidx.compose.ui.geometry.Offset(r, y), androidx.compose.ui.geometry.Offset(size.width - r, y), size.height, androidx.compose.ui.graphics.StrokeCap.Round)
        val end = r + (size.width - 2 * r) * fraction.coerceIn(0f, 1f)
        drawLine(dev.nguekwang.vnitas.ui.theme.LightGray, androidx.compose.ui.geometry.Offset(r, y), androidx.compose.ui.geometry.Offset(end, y), size.height, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

/**
 * Where a text goes across (AGENTS.md): a sentence (it ends with a full stop, question or
 * exclamation mark) starts at the left; anything else, such as a name or a short reason, is centered.
 */
fun alignFor(text: String): androidx.compose.ui.text.style.TextAlign =
    if (dev.nguekwang.vnitas.isSentence(text)) androidx.compose.ui.text.style.TextAlign.Start
    else androidx.compose.ui.text.style.TextAlign.Center

@Composable
fun ErrorBanner(message: String, onRetry: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The reason stays as text: the warning sign alone would not say how to fix it.
        Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Spacer(Modifier.width(10.dp))
        Text(message, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium, textAlign = alignFor(message), modifier = Modifier.weight(1f))
        if (onRetry != null) OutlinedButton(onClick = onRetry) { Icon(Icons.Filled.Refresh, "Retry") }
    }
}

/**
 * A symbol button that is there only while it can be pressed. Material dims an unavailable button
 * by making it see-through, which the app does not use; its place stays so the row does not move.
 */
@Composable
fun ShownIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    if (enabled) androidx.compose.material3.IconButton(onClick = onClick, modifier = modifier, content = content)
    else Spacer(modifier.minimumInteractiveComponentSize())
}

/**
 * A symbol that is on or off, such as the chosen tool: the chosen one sits on a #666666 pill (the
 * same round shape as the other toggles), the others are bare. Both stay #F3F3F3.
 */
@Composable
fun ToggleSymbol(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.material3.IconToggleButton(
        checked = checked, onCheckedChange = onCheckedChange,
        // The pill is drawn smaller than what is touched, so two of them, or one and its
        // neighbor, never nearly touch (AGENTS.md).
        modifier = modifier.then(if (checked) Modifier.drawBehind {
            val gap = (Clearance / 2).toPx()
            val pill = androidx.compose.ui.geometry.Size(size.width - 2 * gap, size.height - 2 * gap)
            drawRoundRect(
                dev.nguekwang.vnitas.ui.theme.DarkGray, androidx.compose.ui.geometry.Offset(gap, gap), pill,
                androidx.compose.ui.geometry.CornerRadius(pill.minDimension / 2),
            )
        } else Modifier),
        colors = androidx.compose.material3.IconButtonDefaults.iconToggleButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface, checkedContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        content = content,
    )
}

/** A filled button: #666666 with #F3F3F3 on it (the app's one kind of fill). */
@Composable
fun FillButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    androidx.compose.material3.Button(
        onClick = onClick, modifier = modifier,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = dev.nguekwang.vnitas.ui.theme.DarkGray, contentColor = dev.nguekwang.vnitas.ui.theme.LightGray,
        ),
        content = content,
    )
}

/** Dialog buttons drawn as a check mark and a cross. The check mark is there only once it can be pressed. */
@Composable
fun OkButton(onClick: () -> Unit, enabled: Boolean = true, danger: Boolean = false) {
    // Hidden, taking no room, until it can be used: cancel then sits alone in the middle.
    if (!enabled) return
    androidx.compose.material3.TextButton(onClick = onClick) {
        // Always #F3F3F3: an Unspecified tint drew the symbol in its own black.
        Icon(Icons.Filled.Check, "OK", tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun CancelButton(onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) { Icon(Icons.Filled.Close, "Cancel") }
}

/** A dialog title: an icon, then an optional name or number. */
@Composable
fun DialogTitle(icon: ImageVector, text: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        if (text != null) {
            Spacer(Modifier.width(10.dp))
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A round-cornered #666666 outline around one group of the temperatio tab. Groups in frames need no divider between them. */
@Composable
fun GroupFrame(onClick: (() -> Unit)? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = androidx.compose.material3.OutlinedTextFieldDefaults.shape
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(shape).border(1.dp, dev.nguekwang.vnitas.ui.theme.DarkGray, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        content = content,
    )
}

/** The first line of a [GroupFrame]: whose group it is as a symbol, its main [value] in the middle, and a symbol button at the right end if any. */
@Composable
fun GroupLine(icon: ImageVector, label: String, value: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface) }
        Text(value, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { trailing?.invoke() }
    }
}

/** A page over the whole screen, opened from a symbol. The device's back gesture closes it. */
@Composable
fun FullPage(onClose: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            NoDimBehind()
            content()
        }
    }
}

/** A detail line: an icon in place of the field name, then the value. */
@Composable
fun InfoLine(icon: ImageVector, value: String, label: String, color: androidx.compose.ui.graphics.Color? = null) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, tint = color ?: MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color ?: androidx.compose.ui.graphics.Color.Unspecified)
    }
}

/**
 * What is left of the old top app bar: a thin row with the screen's symbols on the right and,
 * where there is one, the folder or name on the left. No title bar and no gap for the status bar
 * (the screen around it already leaves that). Back is the phone's own back gesture.
 */
@Composable
fun ToolRow(title: (@Composable () -> Unit)? = null, actions: @Composable RowScope.() -> Unit) {
    // Always as tall as a symbol button, so a row with only a path sits where the others do.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { title?.invoke() }
        actions()
    }
}

/** The row of symbols that picks a horrea kind, with the shown kind's own symbols at its right end. */
typealias HorreaHeader = @Composable (actions: @Composable RowScope.() -> Unit) -> Unit

/**
 * The one row of symbols under the bottom tabs that picks a sub tab (fons, officina, horrea), always the
 * full width, with the shown screen's own symbols, if any, on a row under it at its right end. The
 * shown sub tab sits on the shared pill ([ToggleSymbol]), like the selected mode (AGENTS.md), not on
 * an underline.
 */
@Composable
fun SubTabs(selected: Int, subTabs: List<Pair<ImageVector, String>>, onSelect: (Int) -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        // The sub tabs always take the full width, so they sit in the same place on every screen
        // whether or not that screen has symbols of its own. The space under them keeps the selected
        // pill off what comes next (the camera preview, a list).
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            subTabs.forEachIndexed { i, (icon, label) ->
                ToggleSymbol(checked = selected == i, onCheckedChange = { onSelect(i) }) { Icon(icon, label, Modifier.size(24.dp)) }
            }
        }
        // The shown screen's own symbols (search, sort) go on a thin row under the sub tabs, at the
        // right end; a screen with none adds no height.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * The one dialog that asks for a name or a short text: the dialog's symbol, a text field, and
 * OK while [valid] holds for the trimmed text. [onOk] gets the trimmed text.
 */
@Composable
fun NameDialog(
    icon: ImageVector,
    initial: String,
    onDismiss: () -> Unit,
    singleLine: Boolean = true,
    valid: (String) -> Boolean = { it.isNotBlank() },
    onOk: (String) -> Unit,
) {
    var text by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(initial) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(icon) },
        // The typed name is centered too (AGENTS.md: center everything; a name is not a sentence).
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = singleLine,
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            )
        },
        confirmButton = { OkButton({ onOk(text.trim()) }, enabled = valid(text.trim())) },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** The one yes/no dialog (delete, clear): the symbol and what it acts on, an optional [text], OK and cancel. */
@Composable
fun ConfirmDialog(
    icon: ImageVector,
    name: String?,
    onDismiss: () -> Unit,
    danger: Boolean = false,
    text: (@Composable () -> Unit)? = null,
    onOk: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(icon, name) },
        text = text,
        confirmButton = { OkButton(onOk, danger = danger) },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/**
 * The right end of the horrea row: search, sort, view, in this order. A sub tab without one of them
 * takes no place for it (owner, 2027-01-01: no empty place at the right end).
 */
@Composable
fun HorreaActions(onSearch: () -> Unit, sort: (@Composable () -> Unit)? = null, view: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            androidx.compose.material3.IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, "Search") }
        }
        if (sort != null) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { sort() }
        if (view != null) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { view() }
    }
}

/**
 * The one dialog of the app. Nothing see-through (owner, 2026-12-31): Material and the platform
 * darken the screen behind a dialog with a see-through shade, so the shade is turned off and the
 * dialog is told apart by a #666666 outline on the ground instead.
 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: androidx.compose.ui.window.DialogProperties = androidx.compose.ui.window.DialogProperties(),
) {
    val host = androidx.compose.ui.platform.LocalContext.current.dialogHost()
    androidx.compose.runtime.DisposableEffect(host) {
        host?.onDialog(true)
        onDispose { host?.onDialog(false) }
    }
    // Centered, across and down (AGENTS.md): Material puts the title and text at the start and the
    // buttons at the end, so each slot is laid out centered here, and cancel and OK go in one
    // centered row in the confirm slot.
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            NoDimBehind()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                dismissButton?.invoke()
                confirmButton()
            }
        },
        modifier = modifier.border(1.dp, dev.nguekwang.vnitas.ui.theme.DarkGray, MaterialTheme.shapes.extraLarge),
        dismissButton = null,
        icon = if (icon == null) null else ({ Centered(icon) }),
        title = if (title == null) null else ({ Centered(title) }),
        // The text slot is centered as a block but keeps its own alignment: sentences start at the
        // left (owner, 2026-12-31), while a field or a single label sits in the middle.
        text = if (text == null) null else ({ Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { text() } }),
        properties = properties,
        tonalElevation = 0.dp,
    )
}

/** A dialog slot centered across, with its text centered too. */
@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        androidx.compose.material3.ProvideTextStyle(
            androidx.compose.ui.text.TextStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            content,
        )
    }
}

/** Call inside a dialog's content: turns off the see-through shade the window puts behind the dialog. */
@Composable
fun NoDimBehind() {
    val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    androidx.compose.runtime.SideEffect {
        window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window?.setDimAmount(0f)
    }
}
