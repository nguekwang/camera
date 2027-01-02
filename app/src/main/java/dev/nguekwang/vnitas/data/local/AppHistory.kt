package dev.nguekwang.vnitas.data.local

import android.content.Context
import dev.nguekwang.vnitas.BuildConfig
import dev.nguekwang.vnitas.FileNaming
import dev.nguekwang.vnitas.Fixed
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.data.api.ApiJson
import dev.nguekwang.vnitas.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.io.IOException

/** One connection to a service, or one update of the app. [error] is null when it worked; the key or token is never in it. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class HistoryEntry(
    /** [AppHistory.B2], [AppHistory.GITHUB] or [AppHistory.APP]. */
    val service: String,
    /** "connect" (the button in temperatio) or "sync" (the B2 list, manual or hourly) or "update" (the app). */
    val action: String,
    val ok: Boolean,
    /** The bucket, the GitHub user or the app's version. */
    val account: String? = null,
    val files: Int? = null,
    val removed: Int? = null,
    val error: String? = null,
    // Always written: left out, it would read back as the time of reading.
    @EncodeDefault val time: String = Fixed.dateTime(),
)

/**
 * Every connection to B2 and GitHub and every update of the app, oldest first, in local://history.json: a JSON array
 * with one entry a line. Nothing is ever dropped from it. Without "All files access" (or with the
 * root's memory card out) it is kept in the app's own storage, and joins the file in local://
 * at the first entry after that is back.
 */
class AppHistory(private val context: Context, private val settings: SettingsRepository) {
    private val lock = Mutex()

    private val own get() = File(context.getExternalFilesDir(null) ?: context.filesDir, NAME)

    fun file(): File =
        if (!StorageAccess.granted(context)) own
        else StorageAccess.volumes(context).first().root.takeIf { it.isDirectory }?.let { File(it, NAME) } ?: own

    /**
     * Adds [entry]; false when it could not be written, which never stops what was connecting. The
     * failure shows where a failed sync does, unless one is already shown there.
     */
    suspend fun add(entry: HistoryEntry): Boolean {
        try {
            withContext(Dispatchers.IO) { lock.withLock { write(entry) } }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (settings.current().lastSyncError.isEmpty()) {
                settings.setSyncResult(System.currentTimeMillis(), "History not saved\nCheck the device storage")
            }
            return false
        }
    }

    suspend fun of(service: String): List<HistoryEntry> = all().filter { it.service == service }

    /** Every entry, newest first. Throws when the file is there but cannot be read. */
    suspend fun all(): List<HistoryEntry> = withContext(Dispatchers.IO) {
        lock.withLock {
            listOf(file(), own).distinct().filter { it.exists() }
                .flatMap { ApiJson.decodeFromString<List<HistoryEntry>>(it.readText()) }
                // Stable, so entries of the same second keep their order.
                .sortedBy { it.time }.asReversed()
        }
    }

    /** Adds the version that runs now when it is not the one last added (a first install or an update). */
    suspend fun addVersion() {
        val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)
        if (prefs.getInt("version", 0) == BuildConfig.VERSION_CODE) return
        val at = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.takeIf { it > 0 } ?: System.currentTimeMillis()
        val added = add(HistoryEntry(APP, "update", ok = true, account = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", time = Format.date(at)))
        if (added) prefs.edit().putInt("version", BuildConfig.VERSION_CODE).apply()
    }

    private fun write(entry: HistoryEntry) {
        val target = file()
        val waiting = own.takeIf { it != target && it.exists() }
        val all = read(target) + (waiting?.let(::read) ?: emptyList()) +
            ApiJson.encodeToJsonElement(HistoryEntry.serializer(), entry)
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
        const val NAME = "history.json"
        const val B2 = "B2"
        const val GITHUB = "GitHub"
        const val APP = "App"
    }
}
