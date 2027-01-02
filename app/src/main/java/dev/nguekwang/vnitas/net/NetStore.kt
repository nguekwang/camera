package dev.nguekwang.vnitas.net

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One save that waits or is on its way: the entry, only its sound or not, to B2 or to this phone. */
@Serializable
data class NetJob(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val part: Int = 0,
    val audio: Boolean = false,
    val b2: Boolean = false,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun line(jobs: List<NetJob>): String = json.encodeToString(jobs)

        /** What [line] wrote; nothing when it cannot be read. */
        fun ofLine(line: String?): List<NetJob> =
            runCatching { json.decodeFromString<List<NetJob>>(line.orEmpty()) }.getOrDefault(emptyList())
    }
}

/** What the indago tab keeps on this phone: the channels and pages added, which entries were saved, and the saves still to do. */
class NetStore(context: Context) {
    private val prefs = context.getSharedPreferences("net", Context.MODE_PRIVATE)

    private val _sources = MutableStateFlow(
        prefs.getString(SOURCES, null).orEmpty().lines().mapNotNull(NetSource::ofLine),
    )
    val sources: StateFlow<List<NetSource>> = _sources

    private val _saved = MutableStateFlow(prefs.getStringSet(SAVED, null).orEmpty().toSet())
    /** The [NetItem.id] of every entry saved, to this phone or to B2. */
    val saved: StateFlow<Set<String>> = _saved

    /** The lists read since the app started, by [NetSource.key], so opening a channel again is quick. */
    val lists = java.util.concurrent.ConcurrentHashMap<String, List<NetItem>>()

    fun add(source: NetSource) = set(once(_sources.value + source))

    fun remove(source: NetSource) = set(_sources.value.filter { it.key != source.key })

    /** Puts in what was found out about [source]. A channel added twice, as by handle and by ID, stays once. */
    fun update(source: NetSource) = set(
        once(_sources.value.map { if (it.key == source.key) source else it }),
    )

    private fun once(list: List<NetSource>) = list.distinctBy { it.key }.distinctBy { it.same }

    @Synchronized
    private fun set(list: List<NetSource>) {
        _sources.value = list
        prefs.edit { putString(SOURCES, list.joinToString("\n") { it.line() }) }
    }

    @Synchronized
    fun markSaved(id: String) {
        _saved.value += id
        prefs.edit { putStringSet(SAVED, _saved.value) }
    }

    private val _queue = MutableStateFlow(NetJob.ofLine(prefs.getString(QUEUE, null)))
    /** The saves still to do, in their order; the first is the one on its way. It outlives the app's process. */
    val queue: StateFlow<List<NetJob>> = _queue

    /** Puts [jobs] at the end. One that waits already stays once. */
    fun enqueue(jobs: List<NetJob>) = setQueue { q -> q + jobs.filter { j -> q.none { it.id == j.id } }.distinctBy { it.id } }

    fun dequeue(id: String) = setQueue { q -> q.filter { it.id != id } }

    fun clearQueue() = setQueue { emptyList() }

    @Synchronized
    private fun setQueue(change: (List<NetJob>) -> List<NetJob>) {
        _queue.value = change(_queue.value)
        prefs.edit { putString(QUEUE, NetJob.line(_queue.value)) }
    }

    private companion object {
        const val QUEUE = "queue"
        const val SOURCES = "sources"
        const val SAVED = "saved"
    }
}
