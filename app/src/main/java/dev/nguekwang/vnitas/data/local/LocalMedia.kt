package dev.nguekwang.vnitas.data.local

import androidx.paging.PagingSource
import androidx.paging.PagingState
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.MediaFile
import java.io.File

/**
 * The phone's own files as [MediaFile]s, so the players and the photo viewer of horrea open them
 * too. Their path is the absolute one: it starts with "/", which a path on B2 never does.
 */
object LocalMedia {
    fun isLocal(path: String): Boolean = path.startsWith("/")

    fun of(file: File): MediaFile = of(file, file.length(), file.lastModified())

    private fun of(file: File, size: Long, modified: Long): MediaFile {
        val path = file.absolutePath
        val parent = MediaTypes.parentOf(path)
        return MediaFile(
            path = path,
            // Changes with the file, so a picture kept in memory is not shown for a newer file.
            fileId = "$modified-$size",
            name = file.name,
            parent = parent,
            ext = MediaTypes.extension(path),
            kind = MediaTypes.kindOf(path).code,
            size = size,
            contentType = "",
            modified = modified,
            sha1 = null,
            syncGen = 0,
            albumKey = MediaTypes.nameOf(parent),
        )
    }

    /** The file at [path], or null when it is gone. Blocks, like [LocalFiles]. */
    fun get(path: String): MediaFile? = File(path).takeIf { it.isFile }?.let(::of)

    /** The files of the one folder [query] names, of its kinds and in its order. Blocks. */
    fun list(query: FileQuery): List<MediaFile> {
        val files = LocalFiles.list(File(query.parent!!), showHidden = !query.hideHelperFiles, query.sort)
            .filter { !it.isDir && (query.kinds.isEmpty() || it.kind in query.kinds) }
            .map { of(it.file, it.size, it.modified) }
        return query.limit?.let { files.take(it) } ?: files
    }
}

/** A list read whole, as one page. */
class OnePageSource(private val read: suspend () -> List<MediaFile>) : PagingSource<Int, MediaFile>() {
    override fun getRefreshKey(state: PagingState<Int, MediaFile>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, MediaFile> = try {
        LoadResult.Page(read(), prevKey = null, nextKey = null)
    } catch (e: dev.nguekwang.vnitas.core.UserError) {
        LoadResult.Error(e)
    }
}
