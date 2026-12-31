package dev.nguekwang.camera.ui.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Step-by-step guides for getting a key onto a device's terminal (Termux on the phone, or the
 * Arch PC): the first time registers it there, later times only show it, to paste into Settings.
 * Every command has its own copy button. The commands never contain a key: the first-time
 * command asks for it with `read`, so it is not left in the shell's history.
 */
data class GuideStep(val text: String, val command: String? = null)

data class Guide(val title: String, val firstTime: List<GuideStep>, val laterTimes: List<GuideStep>)

object Guides {
    val B2 = Guide(
        title = "B2 key",
        firstTime = listOf(
            GuideStep(
                "In the Backblaze B2 web console, open Application Keys and add a new key, " +
                    "allowed to the one bucket only (fons does not take a key for all buckets). " +
                    "Keep the keyID and applicationKey: the applicationKey is shown only once.",
            ),
            GuideStep("Install rclone. On the phone (Termux):", "pkg install rclone"),
            GuideStep("Or on the PC (Arch Linux):", "sudo pacman -S rclone"),
            GuideStep(
                "Register the key as the rclone remote \"b2\". The command asks for the keyID, " +
                    "then the applicationKey (not shown while typing).",
                "read -rp 'keyID: ' id; read -rsp 'applicationKey: ' key; echo; " +
                    "rclone config create b2 b2 account=\"\$id\" key=\"\$key\"; unset id key",
            ),
            GuideStep(
                "Show the key. Paste account into keyID and key into applicationKey here, " +
                    "enter the bucket, and press the test button.",
                "rclone config show b2",
            ),
        ),
        laterTimes = listOf(
            GuideStep(
                "On a device where the first time is done, show the key and paste account " +
                    "into keyID and key into applicationKey.",
                "rclone config show b2",
            ),
        ),
    )

    val GH = Guide(
        title = "GitHub token",
        firstTime = listOf(
            GuideStep("Install the GitHub command line tool. On the phone (Termux):", "pkg install gh"),
            GuideStep("Or on the PC (Arch Linux):", "sudo pacman -S github-cli"),
            GuideStep(
                "Sign in. It shows a one-time code and opens GitHub in the browser; enter the code there.",
                "gh auth login --hostname github.com --git-protocol https --web",
            ),
            GuideStep(
                "Show the token. Paste it into GitHub token here and press the check button.",
                "gh auth token",
            ),
        ),
        laterTimes = listOf(
            GuideStep(
                "On a device where the first time is done, show the token and paste it here.",
                "gh auth token",
            ),
        ),
    )
}

/** The guide button: opens [guide] as a page over the settings. */
@Composable
fun GuideButton(guide: Guide, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Guide")
    }
    if (open) GuidePage(guide) { open = false }
}

/** The guide page, full screen. The device's back gesture closes it. */
@Composable
fun GuidePage(guide: Guide, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(guide.title, style = MaterialTheme.typography.titleLarge)
                Section("First time", guide.firstTime)
                Section("From the second time", guide.laterTimes)
            }
        }
    }
}

@Composable
private fun Section(heading: String, steps: List<GuideStep>) {
    Text(heading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
    steps.forEachIndexed { i, step ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${i + 1}. ${step.text}", style = MaterialTheme.typography.bodyMedium)
            step.command?.let { CommandBlock(it) }
        }
    }
}

/** A command in a gray box, with a button that copies exactly that text. */
@Composable
private fun CommandBlock(command: String) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            command,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            softWrap = false,
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(vertical = 12.dp),
        )
        IconButton(onClick = { copyCommand(context, "command", command) }) {
            Icon(Icons.Filled.ContentCopy, "Copy: $command")
        }
    }
}

/** Puts [command] on the clipboard. The command is not secret, so Android may show it in its copy preview. */
internal fun copyCommand(context: Context, label: String, command: String) {
    val clip = ClipData.newPlainText(label, command)
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
