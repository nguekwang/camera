package dev.nguekwang.vnitas.ui.temperatio

import dev.nguekwang.vnitas.ui.common.FillButton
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Step-by-step guides for getting a key onto a device's terminal (Termux on the phone, or the
 * Arch PC): the first time registers it there, later times only show it, to paste into temperatio.
 * Every command has its own copy button. The commands never contain a key: the first-time
 * command asks for it with `read`, so it is not left in the shell's history.
 */
/** A command to copy. [label] names where it runs ("On Arch", "On Termux") when a step has several. */
data class GuideCommand(val text: String, val label: String? = null)

/** One numbered step. [link] puts a web address on the words that name the page ([link].first must be in [text]). */
data class GuideStep(
    val text: String,
    val commands: List<GuideCommand> = emptyList(),
    val link: Pair<String, String>? = null,
)

data class Guide(val title: String, val firstTime: List<GuideStep>, val laterTimes: List<GuideStep>)

private fun cmd(text: String) = listOf(GuideCommand(text))
private fun install(arch: String, termux: String) =
    listOf(GuideCommand(arch, "On Arch"), GuideCommand(termux, "On Termux"))

object Guides {
    /** Backblaze's Application Keys page (asks to sign in first). */
    const val B2_KEYS_URL = "https://secure.backblaze.com/app_keys.htm"

    /** Where gh's one-time code is entered. */
    const val GH_DEVICE_URL = "https://github.com/login/device"

    val B2 = Guide(
        title = "B2 key",
        firstTime = listOf(
            GuideStep(
                "Open Application Keys and add a new key, allowed to the one bucket only " +
                    "(VNITAS does not take a key for all buckets). Keep the keyID and applicationKey: " +
                    "the applicationKey is shown only once.",
                link = "Application Keys" to B2_KEYS_URL,
            ),
            GuideStep("Install rclone.", install("sudo pacman -S rclone", "pkg install rclone")),
            GuideStep(
                "Register the key as the rclone remote \"b2\". The command asks for the keyID, " +
                    "then the applicationKey (not shown while typing).",
                cmd(
                    "read -rp 'keyID: ' id; read -rsp 'applicationKey: ' key; echo; " +
                        "rclone config create b2 b2 account=\"\$id\" key=\"\$key\"; unset id key",
                ),
            ),
            GuideStep(
                "Show the key. Paste account into keyID and key into applicationKey here, " +
                    "enter the bucket, and press the test button.",
                cmd("rclone config show b2"),
            ),
        ),
        laterTimes = listOf(
            GuideStep(
                "On a device where the first time is done, show the key and paste account " +
                    "into keyID and key into applicationKey. The key itself is on Application Keys.",
                cmd("rclone config show b2"),
                link = "Application Keys" to B2_KEYS_URL,
            ),
        ),
    )

    val GH = Guide(
        title = "GitHub token",
        firstTime = listOf(
            GuideStep("Install the GitHub command line tool.", install("sudo pacman -S github-cli", "pkg install gh")),
            GuideStep(
                "Sign in. It shows a one-time code; enter it at Device activation.",
                cmd("gh auth login --hostname github.com --git-protocol https --web"),
                link = "Device activation" to GH_DEVICE_URL,
            ),
            GuideStep(
                "Show the token. Paste it into GitHub token here and press the check button.",
                cmd("gh auth token"),
            ),
        ),
        laterTimes = listOf(
            GuideStep(
                "On a device where the first time is done, show the token and paste it here.",
                cmd("gh auth token"),
            ),
        ),
    )
}

/**
 * The two buttons under a key's fields: Connect (save and test) and Guide, side by side, the same
 * width and color, together as wide as the fields. Shared by the B2 key and the GitHub token.
 * Symbols only, with no text label on them (AGENTS.md).
 */
@Composable
fun KeyButtons(guide: Guide, testing: Boolean, connectDescription: String, onConnect: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Not disabled while testing (Material would make it see-through): a second tap does nothing.
        FillButton(onClick = { if (!testing) onConnect() }, modifier = Modifier.weight(1f)) {
            if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(Icons.Filled.CloudSync, connectDescription, Modifier.size(18.dp))
        }
        FillButton(onClick = { open = true }, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, "Guide", Modifier.size(18.dp))
        }
    }
    if (open) GuidePage(guide) { open = false }
}

/**
 * The guide page, full screen. The device's back gesture closes it. No headings (AGENTS.md): the
 * first-time steps and the later-time steps are two groups set apart by space, centered
 * down. The steps are sentences, left-aligned.
 */
@Composable
fun GuidePage(guide: Guide, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            dev.nguekwang.vnitas.ui.common.NoDimBehind()
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val screen = maxHeight
                Column(
                    Modifier.verticalScroll(rememberScrollState()).heightIn(min = screen).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Steps(guide.firstTime)
                    Spacer(Modifier.height(16.dp))
                    Steps(guide.laterTimes)
                }
            }
        }
    }
}

@Composable
private fun Steps(steps: List<GuideStep>) {
    steps.forEachIndexed { i, step ->
        // A step is a sentence, so it is left-aligned (AGENTS.md); where it runs is a name, centered.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stepText("${i + 1}. ", step), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
            step.commands.forEach { c ->
                if (c.label == null) CommandBlock(c.text)
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(c.label, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    CommandBlock(c.text)
                }
            }
        }
    }
}

/** The step's text, with the page's name underlined as a link that opens in the browser. */
private fun stepText(number: String, step: GuideStep): AnnotatedString = buildAnnotatedString {
    append(number)
    val link = step.link
    val at = link?.let { step.text.indexOf(it.first) } ?: -1
    if (link == null || at < 0) { append(step.text); return@buildAnnotatedString }
    append(step.text.substring(0, at))
    withLink(LinkAnnotation.Url(link.second, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)))) {
        append(link.first)
    }
    append(step.text.substring(at + link.first.length))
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
