package dev.nguekwang.vnitas.data

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.core.UserError
import dev.nguekwang.vnitas.data.api.FolderReq
import dev.nguekwang.vnitas.data.api.IdReq
import dev.nguekwang.vnitas.data.api.RenameReq
import dev.nguekwang.vnitas.data.db.DownloadStatus
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.Folder
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.data.db.PlayHistory
import dev.nguekwang.vnitas.data.db.PlaybackPosition
import dev.nguekwang.vnitas.data.db.Playlist
import dev.nguekwang.vnitas.data.db.PlaylistEntry
import dev.nguekwang.vnitas.data.local.LocalMedia
import dev.nguekwang.vnitas.data.local.OnePageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

@UnstableApi
class LibraryRepository(private val context: Context, private val c: AppContainer) {
    private val files get() = c.db.files()
    private val user get() = c.db.userData()

    fun paged(query: FileQuery): Flow<PagingData<MediaFile>> =
        Pager(PagingConfig(pageSize = 60, prefetchDistance = 120, enablePlaceholders = false, maxSize = 600)) {
            pagingSource(query)
        }.flow

    /** The list of [query], from B2's table or, when its folder is on this phone, from that folder. */
    fun pagingSource(query: FileQuery): PagingSource<Int, MediaFile> =
        if (isLocal(query)) OnePageSource { list(query) } else files.pagingRaw(query.toQuery())

    suspend fun list(query: FileQuery): List<MediaFile> =
        if (isLocal(query)) withContext(Dispatchers.IO) { LocalMedia.list(query) } else files.listRaw(query.toQuery())

    private fun isLocal(query: FileQuery) = query.parent?.let(LocalMedia::isLocal) == true

    suspend fun get(path: String): MediaFile? =
        if (LocalMedia.isLocal(path)) withContext(Dispatchers.IO) { LocalMedia.get(path) } else files.get(path)

    /** The files at [paths] that are still there, on B2 or on this phone, in no fixed order. */
    suspend fun getMany(paths: List<String>): List<MediaFile> {
        val (local, b2) = paths.partition(LocalMedia::isLocal)
        return files.getMany(b2) + withContext(Dispatchers.IO) { local.mapNotNull(LocalMedia::get) }
    }

    fun observe(path: String) = files.observe(path)

    fun subfolders(parent: String): Flow<List<Folder>> = c.db.folders().children(parent)


    /** Every video and song keeps where it stopped, always (owner, 2026-12-31: no setting for it). */
    suspend fun savePosition(path: String, positionMs: Long, durationMs: Long) {
        // Near the end counts as finished: next time start from the beginning.
        if (durationMs > 0 && positionMs > durationMs - 3000) user.clearPosition(path)
        else user.savePosition(PlaybackPosition(path, positionMs, durationMs, System.currentTimeMillis()))
    }

    suspend fun position(path: String): Long {
        return user.position(path)?.positionMs ?: 0
    }

    /** The list of files played last holds B2 files only. */
    suspend fun recordPlay(path: String) {
        if (LocalMedia.isLocal(path)) return
        user.addHistory(PlayHistory(path = path, playedAt = System.currentTimeMillis()))
        user.trimHistory()
    }

    /** Playable URI: the phone's own file, the downloaded copy when there is one, else the B2 URL. */
    suspend fun playableUri(file: MediaFile): String {
        if (LocalMedia.isLocal(file.path)) return File(file.path).toURI().toString()
        val d = c.db.downloads().get(file.path)
        if (d != null && d.status == DownloadStatus.DONE && File(d.localPath).exists()) return File(d.localPath).toURI().toString()
        return c.downloadAuth.urlFor(c.mediaBaseUrl(), file.path)
    }

    /**
     * A metadata reader opened on [file]: the downloaded copy when there is one, else the B2 URL
     * with the download token. The caller releases it.
     */
    suspend fun openRetriever(file: MediaFile): android.media.MediaMetadataRetriever {
        val r = android.media.MediaMetadataRetriever()
        try {
            val uri = playableUri(file)
            if (uri.startsWith("file:")) r.setDataSource(File(java.net.URI(uri)).absolutePath)
            else r.setDataSource(uri, mapOf("Authorization" to c.downloadAuth.current().token))
        } catch (e: Exception) {
            runCatching { r.release() }
            throw e
        }
        return r
    }

    /** Same-name subtitle files next to a video: movie.mkv -> movie.srt, movie.ja.vtt, ... */
    suspend fun subtitlesFor(video: MediaFile): List<MediaFile> {
        val base = video.name.substringBeforeLast('.')
        val beside = if (LocalMedia.isLocal(video.path)) list(FileQuery(parent = video.parent)).filter { it.ext in MediaTypes.SUBTITLE_EXT }
        else files.filesWithExt(video.parent, MediaTypes.SUBTITLE_EXT.toList())
        return beside.filter { it.name.startsWith("$base.") }
    }

    suspend fun siblings(file: MediaFile): List<MediaFile> =
        if (LocalMedia.isLocal(file.path)) list(FileQuery(parent = file.parent, kinds = setOf(file.mediaKind), hideHelperFiles = !file.name.startsWith(".")))
        else files.siblings(file.parent, file.kind)

    // --- file management (needs a write token on the server) ---

    suspend fun rename(file: MediaFile, newPath: String): MediaFile {
        validateName(newPath)
        val dto = c.api().rename(RenameReq(file.fileId, newPath))
        val gen = System.currentTimeMillis()
        val updated = SyncEngine.toEntity(dto, gen).copy(
            title = file.title, artist = file.artist, album = file.album, albumKey = file.albumKey,
            artistKey = file.artistKey, trackNo = file.trackNo, durationMs = file.durationMs,
            metaState = file.metaState, artPath = file.artPath, takenAt = file.takenAt,
        )
        c.db.files().delete(file.path)
        c.db.files().upsert(listOf(updated))
        c.db.folders().upsert(MediaTypes.ancestors(updated.path).map { Folder(it, MediaTypes.parentOf(it), MediaTypes.nameOf(it), gen) })
        user.movePath(file.path, updated.path)
        return updated
    }

    suspend fun delete(file: MediaFile) {
        c.api().delete(IdReq(file.fileId))
        files.delete(file.path)
        deleteDownload(file.path)
        user.removeFavorite(file.path)
        user.clearPosition(file.path)
    }

    suspend fun makeFolder(parent: String, name: String) {
        validateName(name)
        if (name.contains('/')) throw UserError("A folder name cannot contain /")
        val path = parent + name + "/"
        c.api().folder(FolderReq(path))
        c.db.folders().upsert(listOf(Folder(path, parent, name, System.currentTimeMillis())))
    }

    suspend fun deleteDownload(path: String) {
        c.db.downloads().get(path)?.let { File(it.localPath).delete() }
        c.db.downloads().delete(path)
    }

    // --- playlists ---

    fun playlists() = c.db.playlists().playlists()

    suspend fun createPlaylist(name: String): Long =
        c.db.playlists().create(Playlist(name = name.trim().ifEmpty { "New playlist" }, createdAt = System.currentTimeMillis()))

    suspend fun addToPlaylist(id: Long, paths: List<String>) {
        val start = c.db.playlists().nextPosition(id)
        c.db.playlists().addEntries(paths.mapIndexed { i, p -> PlaylistEntry(id, start + i, p) })
    }

    suspend fun playlistTracks(id: Long) = c.db.playlists().tracks(id)

    suspend fun deletePlaylist(id: Long) = c.db.playlists().delete(id)

    suspend fun removeFromPlaylist(id: Long, path: String) = c.db.playlists().removeEntry(id, path)

    fun countByKind(kind: MediaKind) = FileQuery(kinds = setOf(kind))

    private fun validateName(path: String) {
        if (path.isBlank()) throw UserError("Enter a name")
        if (path.split('/').any { it == "." || it == ".." }) throw UserError("That name cannot be used")
        if (path.startsWith("/")) throw UserError("A name cannot start with /")
    }
}
