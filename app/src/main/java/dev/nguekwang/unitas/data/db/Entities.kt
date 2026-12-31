package dev.nguekwang.unitas.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.nguekwang.unitas.core.MediaKind

/**
 * One file in the bucket. The key is the path (relative to the server's
 * prefix) so favorites, positions and history survive a re-upload.
 */
@Entity(
    tableName = "files",
    indices = [
        Index("parent"), Index(value = ["kind", "name"]), Index(value = ["kind", "modified"]),
        Index(value = ["kind", "size"]), Index("sha1"), Index("albumKey"), Index("artistKey"),
        Index("metaState"),
    ],
)
data class MediaFile(
    @PrimaryKey val path: String,
    val fileId: String,
    val name: String,
    val parent: String,
    val ext: String,
    val kind: Int,
    val size: Long,
    val contentType: String,
    val modified: Long,
    val sha1: String?,
    val syncGen: Long,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    /** album, or the folder name when the file has no album tag */
    val albumKey: String = "",
    /** artist, or "" when unknown */
    val artistKey: String = "",
    val trackNo: Int? = null,
    val durationMs: Long? = null,
    /** 0 = not read yet, 1 = read, 2 = failed */
    val metaState: Int = 0,
    val artPath: String? = null,
    val takenAt: Long? = null,
) {
    val mediaKind: MediaKind get() = MediaKind.fromCode(kind)
    val displayTitle: String get() = title?.takeIf { it.isNotBlank() } ?: name
}

@Entity(tableName = "folders", indices = [Index("parent")])
data class Folder(
    @PrimaryKey val path: String,
    val parent: String,
    val name: String,
    val syncGen: Long,
)

@Entity(tableName = "favorites")
data class Favorite(@PrimaryKey val path: String, val addedAt: Long)

@Entity(tableName = "positions")
data class PlaybackPosition(
    @PrimaryKey val path: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

@Entity(tableName = "history", indices = [Index("path"), Index("playedAt")])
data class PlayHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String,
    val playedAt: Long,
)

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(tableName = "playlist_entries", primaryKeys = ["playlistId", "position"], indices = [Index("path")])
data class PlaylistEntry(val playlistId: Long, val position: Int, val path: String)

@Entity(tableName = "downloads")
data class Download(
    @PrimaryKey val path: String,
    val localPath: String,
    /** see [DownloadStatus] */
    val status: Int,
    val bytes: Long,
    val total: Long,
    val error: String? = null,
    val createdAt: Long,
)

object DownloadStatus {
    const val QUEUED = 0
    const val RUNNING = 1
    const val DONE = 2
    const val FAILED = 3
}

/** The music queue, so it can be restored (without playing) after a restart. */
@Entity(tableName = "queue")
data class QueueItem(@PrimaryKey val position: Int, val path: String)

data class AlbumRow(
    val albumKey: String,
    val artistKey: String,
    val count: Int,
    val artPath: String?,
)

data class ArtistRow(val artistKey: String, val count: Int, val albums: Int)

data class KindUsage(val kind: Int, val count: Int, val bytes: Long)

data class DuplicateGroup(val sha1: String, val size: Long, val count: Int)

data class PlaylistRow(
    @ColumnInfo(name = "id") val id: Long,
    val name: String,
    val count: Int,
)

data class PhotoFolder(val parent: String, val count: Int, val samplePath: String)
