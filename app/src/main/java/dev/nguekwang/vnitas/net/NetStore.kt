package dev.nguekwang.vnitas.net

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the indago tab keeps on this phone: the channels and pages added, and which entries were saved. */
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

    fun add(source: NetSource) = set(_sources.value.filter { it.key != source.key } + source)

    fun remove(source: NetSource) = set(_sources.value.filter { it.key != source.key })

    /** Puts in what was found out about [source]. A channel added twice, as by handle and by ID, stays once. */
    fun update(source: NetSource) = set(
        _sources.value.map { if (it.key == source.key) source else it }
            .distinctBy { if (it.isChannel && it.channelId != null) it.channelId else it.key },
    )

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

    private companion object {
        const val SOURCES = "sources"
        const val SAVED = "saved"
    }
}
