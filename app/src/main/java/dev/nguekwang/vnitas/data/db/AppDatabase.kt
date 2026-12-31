package dev.nguekwang.vnitas.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MediaFile::class, Folder::class, Favorite::class, PlaybackPosition::class, PlayHistory::class,
        Playlist::class, PlaylistEntry::class, Download::class, QueueItem::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun files(): FileDao
    abstract fun folders(): FolderDao
    abstract fun userData(): UserDataDao
    abstract fun playlists(): PlaylistDao
    abstract fun downloads(): DownloadDao
    abstract fun queue(): QueueDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "library.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
