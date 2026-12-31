package dev.nguekwang.vnitas

import android.content.Context
import android.net.Uri

/** An event: a folder named YYYY-MM-DD_{event_name} that photos, videos and recordings go into. */
data class Event(val folderName: String, val folder: Uri, val startedAt: Long)

/** The event in progress, kept across restarts. */
class EventStore(context: Context) {
    private val prefs = context.getSharedPreferences("event", Context.MODE_PRIVATE)

    var current: Event?
        get() {
            val name = prefs.getString(NAME, null) ?: return null
            val folder = prefs.getString(FOLDER, null)?.let(Uri::parse) ?: return null
            return Event(name, folder, prefs.getLong(STARTED, 0L))
        }
        set(value) {
            prefs.edit().apply {
                if (value == null) {
                    clear()
                } else {
                    putString(NAME, value.folderName)
                    putString(FOLDER, value.folder.toString())
                    putLong(STARTED, value.startedAt)
                }
            }.apply()
        }

    private companion object {
        const val NAME = "folder_name"
        const val FOLDER = "folder_uri"
        const val STARTED = "started_at"
    }
}
