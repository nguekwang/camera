package dev.nguekwang.media.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.nguekwang.media.AppContainer
import dev.nguekwang.media.data.db.FileQuery
import dev.nguekwang.media.data.db.MediaFile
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

/** Favorites and finished downloads as sets, to mark rows. */
@UnstableApi
class MarksViewModel(c: AppContainer) : ViewModel() {
    val favorites: StateFlow<Set<String>> = c.db.userData().favoritePaths().map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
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
