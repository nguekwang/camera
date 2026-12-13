package dev.nguekwang.camera

import android.content.Context
import android.net.Uri

/** The event that is being shot now. Photos, videos and screenshots go into its folder. */
data class Event(val folderName: String, val folder: Uri, val startedAt: Long)

/** Keeps the current event across restarts. There is at most one event at a time. */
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
                if (value == null) clear()
                else {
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
