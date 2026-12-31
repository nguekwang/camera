package dev.nguekwang.camera.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.nguekwang.camera.AppContainer
import dev.nguekwang.camera.data.db.FileQuery
import dev.nguekwang.camera.data.db.MediaFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** A paged list for one query, kept across recompositions and rotation. */
@UnstableApi
class QueryViewModel(c: AppContainer, val query: FileQuery) : ViewModel() {
    val items: Flow<PagingData<MediaFile>> = c.repository.paged(query).cachedIn(viewModelScope)
}

/** Finished downloads as a set, and how far each video or song was played (0 to 1), to mark rows. */
@UnstableApi
class MarksViewModel(c: AppContainer) : ViewModel() {
    val progress: StateFlow<Map<String, Float>> = c.db.userData().positions()
        .map { l -> l.filter { it.durationMs > 0 }.associate { it.path to (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val downloaded: StateFlow<Set<String>> = c.db.downloads().all().map { l -> l.filter { it.status == 2 }.map { it.path }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
}

/** Queries handed to full-screen viewers by id (navigation arguments stay short). */
object QueryHolder {
    private val map = HashMap<Int, FileQuery>()
    private var next = 1

    @Synchronized
    fun put(q: FileQuery): Int {
        val id = next++
        map[id] = q
        if (map.size > 50) map.remove(map.keys.min())
        return id
    }

    @Synchronized
    fun get(id: Int): FileQuery? = map[id]
}
