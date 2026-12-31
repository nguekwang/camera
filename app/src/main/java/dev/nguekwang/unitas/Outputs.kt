package dev.nguekwang.unitas

import android.content.Context
import android.net.Uri

/** Where a finished officina work (an image, a song, a movie or a document) is written out. */
object Outputs {
    /**
     * Makes the file: in the event folder while an event runs, otherwise in the save folder.
     * [kind] is "image", "music", "video" or "doc"; the app names the file. Null when no folder
     * is chosen.
     */
    fun create(context: Context, kind: String, mime: String, extension: String): Uri? {
        val parent = EventStore(context).current?.folder
            ?: SaveFolder(context, SaveFolder.ROOT).uri?.let(SaveFolder::rootDocument)
        return parent?.let { Docs.create(context, it, mime, FileNaming.creationName(kind, extension)) }
    }
}
