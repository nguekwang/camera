package dev.nguekwang.vnitas.net

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the indago tab keeps on this phone: the channels and pages added, and which entries were saved. */
class NetStore(context: Context) {
    private val prefs = context.getSharedPreferences("net", Context.MODE_PRIVATE)

    private val _sources = MutableStateFlow(
        prefs.getString(SOURCES, null).orEmpty().lines().mapNotNull(NetSource::of),
    )
    val sources: StateFlow<List<NetSource>> = _sources

    private val _saved = MutableStateFlow(prefs.getStringSet(SAVED, null).orEmpty().toSet())
    /** The [NetItem.id] of every entry saved, to this phone or to B2. */
    val saved: StateFlow<Set<String>> = _saved

    fun add(source: NetSource) = set(_sources.value.filter { it.name != source.name } + source)

    fun remove(source: NetSource) = set(_sources.value.filter { it.name != source.name })

    private fun set(list: List<NetSource>) {
        _sources.value = list
        prefs.edit { putString(SOURCES, list.joinToString("\n") { it.name.let { n -> if (n.startsWith("youtube.com/")) "https://$n" else n } }) }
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
