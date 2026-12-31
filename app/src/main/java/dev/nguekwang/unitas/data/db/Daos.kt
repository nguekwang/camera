package dev.nguekwang.unitas.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface FileDao {
    @RawQuery(observedEntities = [MediaFile::class, Favorite::class, PlayHistory::class, Download::class])
    fun pagingRaw(query: SupportSQLiteQuery): PagingSource<Int, MediaFile>

    @RawQuery(observedEntities = [MediaFile::class])
    suspend fun listRaw(query: SupportSQLiteQuery): List<MediaFile>

    @Query("SELECT * FROM files WHERE path = :path")
    suspend fun get(path: String): MediaFile?

    @Query("SELECT * FROM files WHERE path = :path")
    fun observe(path: String): Flow<MediaFile?>

    @Query("SELECT * FROM files WHERE path IN (:paths)")
    suspend fun getMany(paths: List<String>): List<MediaFile>

    @Upsert
    suspend fun upsert(files: List<MediaFile>)

    @Query("UPDATE files SET syncGen = :gen, size = :size, modified = :modified, contentType = :contentType WHERE path = :path")
    suspend fun touch(path: String, gen: Long, size: Long, modified: Long, contentType: String)

    @Query("DELETE FROM files WHERE syncGen < :gen")
    suspend fun deleteOlderThan(gen: Long): Int

    @Query("DELETE FROM files WHERE path = :path")
    suspend fun delete(path: String)

    @Query("SELECT COUNT(*) FROM files")
    fun count(): Flow<Int>

    @Query("SELECT * FROM files WHERE kind = 2 AND metaState = 0 LIMIT :limit")
    suspend fun needingMetadata(limit: Int): List<MediaFile>

    @Query("SELECT COUNT(*) FROM files WHERE kind = 2 AND metaState = 0")
    fun pendingMetadataCount(): Flow<Int>

    @Query(
        "UPDATE files SET title = :title, artist = :artist, album = :album, albumKey = :albumKey, artistKey = :artistKey, " +
            "trackNo = :trackNo, durationMs = :durationMs, artPath = :artPath, metaState = :state WHERE path = :path"
    )
    suspend fun setMetadata(
        path: String, title: String?, artist: String?, album: String?, albumKey: String, artistKey: String,
        trackNo: Int?, durationMs: Long?, artPath: String?, state: Int,
    )

    @Query("UPDATE files SET metaState = 0 WHERE metaState = 2")
    suspend fun resetFailedMetadata()

    @Query("UPDATE files SET takenAt = :takenAt WHERE path = :path")
    suspend fun setTakenAt(path: String, takenAt: Long)

    @Query(
        "SELECT albumKey, MAX(artistKey) AS artistKey, COUNT(*) AS count, MAX(artPath) AS artPath " +
            "FROM files WHERE kind = 2 GROUP BY albumKey ORDER BY albumKey COLLATE NOCASE"
    )
    fun albums(): PagingSource<Int, AlbumRow>

    @Query(
        "SELECT artistKey, COUNT(*) AS count, COUNT(DISTINCT albumKey) AS albums " +
            "FROM files WHERE kind = 2 GROUP BY artistKey ORDER BY artistKey COLLATE NOCASE"
    )
    fun artists(): PagingSource<Int, ArtistRow>

    @Query("SELECT * FROM files WHERE kind = 2 AND albumKey = :album ORDER BY trackNo, name COLLATE NOCASE")
    suspend fun albumTracks(album: String): List<MediaFile>

    @Query("SELECT * FROM files WHERE kind = 2 AND artistKey = :artist ORDER BY albumKey, trackNo, name COLLATE NOCASE")
    suspend fun artistTracks(artist: String): List<MediaFile>

    @Query("SELECT * FROM files WHERE kind = :kind AND parent = :parent ORDER BY name COLLATE NOCASE")
    suspend fun siblings(parent: String, kind: Int): List<MediaFile>

    @Query("SELECT * FROM files WHERE parent = :parent AND ext IN (:exts)")
    suspend fun filesWithExt(parent: String, exts: List<String>): List<MediaFile>

    @Query(
        "SELECT parent, COUNT(*) AS count, MAX(path) AS samplePath FROM files WHERE kind = 3 " +
            "GROUP BY parent ORDER BY parent COLLATE NOCASE"
    )
    fun photoFolders(): Flow<List<PhotoFolder>>

    @Query("SELECT kind, COUNT(*) AS count, COALESCE(SUM(size), 0) AS bytes FROM files GROUP BY kind")
    fun usage(): Flow<List<KindUsage>>

    @Query(
        "SELECT sha1, size, COUNT(*) AS count FROM files WHERE sha1 IS NOT NULL AND sha1 != '' AND size > 0 " +
            "GROUP BY sha1, size HAVING COUNT(*) > 1 ORDER BY size * (COUNT(*) - 1) DESC"
    )
    fun duplicateGroups(): Flow<List<DuplicateGroup>>

    @Query("SELECT * FROM files WHERE sha1 = :sha1 AND size = :size ORDER BY modified")
    suspend fun bySha1(sha1: String, size: Long): List<MediaFile>

    @Query("SELECT * FROM files ORDER BY size DESC LIMIT :limit")
    fun largest(limit: Int): Flow<List<MediaFile>>
}

@Dao
interface FolderDao {
    @Upsert
    suspend fun upsert(folders: List<Folder>)

    @Query("DELETE FROM folders WHERE syncGen < :gen")
    suspend fun deleteOlderThan(gen: Long): Int

    @Query("SELECT * FROM folders WHERE parent = :parent ORDER BY name COLLATE NOCASE")
    fun children(parent: String): Flow<List<Folder>>

    @Query("SELECT COUNT(*) FROM folders")
    suspend fun count(): Int
}

@Dao
interface UserDataDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(f: Favorite)

    @Query("DELETE FROM favorites WHERE path = :path")
    suspend fun removeFavorite(path: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE path = :path)")
    fun isFavorite(path: String): Flow<Boolean>

    @Query("SELECT path FROM favorites")
    fun favoritePaths(): Flow<List<String>>

    @Upsert
    suspend fun savePosition(p: PlaybackPosition)

    @Query("SELECT * FROM positions WHERE path = :path")
    suspend fun position(path: String): PlaybackPosition?

    @Query("SELECT * FROM positions")
    fun positions(): Flow<List<PlaybackPosition>>

    /** The file of [parent] played last, with where it stopped: "continue from here" for a whole folder. */
    @Query("SELECT p.* FROM positions p JOIN files f ON f.path = p.path WHERE f.parent = :parent ORDER BY p.updatedAt DESC LIMIT 1")
    fun lastInFolder(parent: String): Flow<PlaybackPosition?>

    @Query("DELETE FROM positions WHERE path = :path")
    suspend fun clearPosition(path: String)

    @Insert
    suspend fun addHistory(h: PlayHistory)

    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY playedAt DESC LIMIT 1000)")
    suspend fun trimHistory()

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("UPDATE favorites SET path = :to WHERE path = :from")
    suspend fun moveFavorite(from: String, to: String)

    @Query("UPDATE positions SET path = :to WHERE path = :from")
    suspend fun movePosition(from: String, to: String)

    @Query("UPDATE history SET path = :to WHERE path = :from")
    suspend fun moveHistory(from: String, to: String)

    @Query("UPDATE playlist_entries SET path = :to WHERE path = :from")
    suspend fun movePlaylistEntries(from: String, to: String)

    @Transaction
    suspend fun movePath(from: String, to: String) {
        moveFavorite(from, to)
        movePosition(from, to)
        moveHistory(from, to)
        movePlaylistEntries(from, to)
    }
}

@Dao
interface PlaylistDao {
    @Insert
    suspend fun create(p: Playlist): Long

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :id")
    suspend fun clearEntries(id: Long)

    @Query(
        "SELECT p.id AS id, p.name AS name, COUNT(e.path) AS count FROM playlists p " +
            "LEFT JOIN playlist_entries e ON e.playlistId = p.id GROUP BY p.id ORDER BY p.name COLLATE NOCASE"
    )
    fun playlists(): Flow<List<PlaylistRow>>

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_entries WHERE playlistId = :id")
    suspend fun nextPosition(id: Long): Int

    @Insert
    suspend fun addEntries(e: List<PlaylistEntry>)

    @Query(
        "SELECT f.* FROM playlist_entries e JOIN files f ON f.path = e.path " +
            "WHERE e.playlistId = :id ORDER BY e.position"
    )
    suspend fun tracks(id: Long): List<MediaFile>

    @Query("DELETE FROM playlist_entries WHERE playlistId = :id AND path = :path")
    suspend fun removeEntry(id: Long, path: String)

    @Transaction
    suspend fun delete(id: Long) {
        clearEntries(id)
        deletePlaylist(id)
    }
}

@Dao
interface DownloadDao {
    @Upsert
    suspend fun upsert(d: Download)

    @Query("SELECT * FROM downloads WHERE path = :path")
    suspend fun get(path: String): Download?

    @Query("SELECT * FROM downloads WHERE path = :path")
    fun observe(path: String): Flow<Download?>

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun all(): Flow<List<Download>>

    @Query("UPDATE downloads SET status = :status, bytes = :bytes, total = :total, error = :error WHERE path = :path")
    suspend fun update(path: String, status: Int, bytes: Long, total: Long, error: String?)

    @Query("DELETE FROM downloads WHERE path = :path")
    suspend fun delete(path: String)

    @Query("SELECT COALESCE(SUM(bytes), 0) FROM downloads WHERE status = 2")
    fun doneBytes(): Flow<Long>
}

@Dao
interface QueueDao {
    @Query("SELECT path FROM queue ORDER BY position")
    suspend fun paths(): List<String>

    @Query("DELETE FROM queue")
    suspend fun clear()

    @Insert
    suspend fun insert(items: List<QueueItem>)

    @Transaction
    suspend fun replace(paths: List<String>) {
        clear()
        insert(paths.mapIndexed { i, p -> QueueItem(i, p) })
    }
}
