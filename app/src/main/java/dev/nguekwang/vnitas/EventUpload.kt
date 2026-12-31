package dev.nguekwang.vnitas

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.data.work.WorkScheduler

/**
 * Complete event: the event folder goes to the B2 bucket under transaction/{YYYY-MM-DD_event}/,
 * through the same uploads as the library (WorkScheduler.upload: retried, in the background,
 * the files appear in horrea when done). Sub folders keep their place.
 */
@UnstableApi
object EventUpload {
    const val ROOT = "transaction"

    /** Queues the uploads. Null when queued, otherwise why nothing was sent. */
    fun send(context: Context, event: Event): String? {
        val container = (context.applicationContext as App).container
        if (!container.secrets.hasStored()) return "No B2 key in temperatio"
        val files = runCatching { files(context, event.folder, event.folder, "") }.getOrNull()
            ?: return "The event folder cannot be read"
        files.forEach { (uri, path) -> WorkScheduler.upload(context, uri, "$ROOT/${event.folderName}/$path") }
        return null
    }

    /** Every file under [parent], with its path below the event folder. */
    private fun files(context: Context, tree: Uri, parent: Uri, under: String): List<Pair<Uri, String>> =
        Docs.children(context, tree, parent).flatMap { doc ->
            if (doc.isDir) files(context, tree, doc.uri, "$under${doc.name}/")
            else listOf(doc.uri to "$under${doc.name}")
        }
}
