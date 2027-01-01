package dev.nguekwang.vnitas.data.local

import android.content.Context
import dev.nguekwang.vnitas.FileNaming
import dev.nguekwang.vnitas.Fixed
import dev.nguekwang.vnitas.data.api.ApiJson
import dev.nguekwang.vnitas.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.io.IOException

/** One connection to a service. [error] is null when it worked; the key or token is never in it. */
@Serializable
data class ConnectionEntry(
    /** "B2" or "GitHub". */
    val service: String,
    /** "connect" (the button in temperatio) or "sync" (the B2 list, manual or hourly). */
    val action: String,
    val ok: Boolean,
    /** The bucket or the GitHub user. */
    val account: String? = null,
    val files: Int? = null,
    val removed: Int? = null,
    val error: String? = null,
    val time: String = Fixed.dateTime(),
)

/**
 * Every connection to B2 and GitHub, oldest first, in local://connections.json: a JSON array
 * with one entry a line. Nothing is ever dropped from it. Without "All files access" (or with the
 * root's memory card out) it is kept in the app's own storage, and joins the file in local://
 * at the first entry after that is back.
 */
class ConnectionHistory(private val context: Context, private val settings: SettingsRepository) {
    private val lock = Mutex()

    private val own get() = File(context.getExternalFilesDir(null) ?: context.filesDir, NAME)

    fun file(): File =
        if (!StorageAccess.granted(context)) own
        else StorageAccess.volumes(context).first().root.takeIf { it.isDirectory }?.let { File(it, NAME) } ?: own

    /** Adds [entry]. A failure to write shows where a failed sync does, unless one is already shown there. */
    suspend fun add(entry: ConnectionEntry) {
        try {
            withContext(Dispatchers.IO) { lock.withLock { write(entry) } }
        } catch (e: IOException) {
            if (settings.current().lastSyncError.isEmpty()) {
                settings.setSyncResult(System.currentTimeMillis(), "Connection history not saved\nCheck the device storage")
            }
        }
    }

    private fun write(entry: ConnectionEntry) {
        val target = file()
        val waiting = own.takeIf { it != target && it.exists() }
        val all = read(target) + (waiting?.let(::read) ?: emptyList()) +
            ApiJson.encodeToJsonElement(ConnectionEntry.serializer(), entry)
        // Written beside it, then swapped in: a stop halfway leaves the old file whole.
        val tmp = File(target.path + ".tmp")
        tmp.writeText(all.joinToString(",\n", "[\n", "\n]\n"))
        if (!tmp.renameTo(target)) throw IOException("Could not replace $target")
        waiting?.delete()
    }

    /** What [f] holds. A file that is not a JSON array (edited by hand) is set aside under a dated name, not overwritten. */
    private fun read(f: File): List<JsonElement> {
        if (!f.exists()) return emptyList()
        val text = f.readText()
        runCatching { ApiJson.parseToJsonElement(text) as JsonArray }.getOrNull()?.let { return it }
        val aside = FileNaming.unique(FileNaming.creationName("history", "json")) { File(f.parentFile, it).exists() }
        if (!f.renameTo(File(f.parentFile, aside))) throw IOException("Could not set $f aside")
        return emptyList()
    }

    companion object {
        const val NAME = "connections.json"
    }
}
