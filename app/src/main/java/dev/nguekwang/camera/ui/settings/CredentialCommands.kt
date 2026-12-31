package dev.nguekwang.camera.ui.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * One-line commands the owner pastes into a terminal on the PC (Arch Linux) to show the
 * credentials that the PC already has, so they can be typed into this screen.
 * The buttons copy the command text only: the app never copies a key or token itself.
 * The B2 key has no command: it is set up from several phones, which have no rclone remote,
 * so the owner keeps one bucket-only key from the B2 web console and pastes it on each phone.
 */
object CredentialCommands {
    /** GitHub: the token the gh command line tool is signed in with. */
    const val GH = "gh auth token"
}

/** A button that copies [command] to the clipboard. No sound, no vibration, no message. */
@Composable
fun CopyCommandButton(label: String, command: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedButton(onClick = { copyCommand(context, label, command) }, modifier = modifier) {
        Icon(Icons.Filled.ContentCopy, "Copy the command: $command", Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

internal fun copyCommand(context: Context, label: String, command: String) {
    val clip = ClipData.newPlainText(label, command)
    // The command is not secret, so Android may show it in its own copy preview.
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
