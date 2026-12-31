package dev.nguekwang.camera.data

import dev.nguekwang.camera.core.MediaTypes
import dev.nguekwang.camera.data.api.FileDto
import dev.nguekwang.camera.data.api.FileListDto
import dev.nguekwang.camera.data.db.Folder
import dev.nguekwang.camera.data.db.MediaFile

/** What the sync needs from the database, so it can be tested without Room. */
interface SyncStore {
    suspend fun existing(paths: List<String>): Map<String, MediaFile>
    suspend fun upsertFiles(files: List<MediaFile>)
    suspend fun touch(file: MediaFile, gen: Long)
    suspend fun upsertFolders(folders: List<Folder>)
    suspend fun deleteFilesOlderThan(gen: Long): Int
    suspend fun deleteFoldersOlderThan(gen: Long): Int
}

data class SyncResult(val files: Int, val folders: Int, val removed: Int, val pages: Int)

/**
 * Mirrors the bucket listing into the database one page at a time, so even
 * hundreds of thousands of files never sit in memory together. Rows seen in
 * this run get the new generation; rows not seen are removed at the end
 * (only when the whole listing finished).
 */
class SyncEngine(
    private val list: suspend (start: String?, limit: Int) -> FileListDto,
    private val store: SyncStore,
    private val pageSize: Int = 5000,
    private val batchSize: Int = 500,
) {
    suspend fun run(gen: Long, onProgress: suspend (files: Int) -> Unit = {}): SyncResult {
        var start: String? = null
        var files = 0
        var pages = 0
        val folderSeen = HashSet<String>()
        do {
            val page = list(start, pageSize)
            pages++
            for (chunk in page.files.chunked(batchSize)) {
                files += applyChunk(chunk, gen, folderSeen)
            }
            onProgress(files)
            val next = page.next
            require(next == null || next != start) { "listing did not advance" }
            start = next
        } while (start != null)
        val removed = store.deleteFilesOlderThan(gen)
        store.deleteFoldersOlderThan(gen)
        return SyncResult(files, folderSeen.size, removed, pages)
    }

    private suspend fun applyChunk(chunk: List<FileDto>, gen: Long, folderSeen: MutableSet<String>): Int {
        val real = chunk.filter { !it.isFolder && !it.name.endsWith("/") }
        val newFolders = ArrayList<Folder>()
        for (dto in real) {
            for (f in MediaTypes.ancestors(dto.name)) {
                if (folderSeen.add(f)) {
                    newFolders += Folder(path = f, parent = MediaTypes.parentOf(f), name = MediaTypes.nameOf(f), syncGen = gen)
                }
            }
        }
        if (newFolders.isNotEmpty()) store.upsertFolders(newFolders)

        val files = real.filter { MediaTypes.nameOf(it.name) != ".bzEmpty" }
        val existing = store.existing(files.map { it.name })
        val fresh = ArrayList<MediaFile>()
        for (dto in files) {
            val old = existing[dto.name]
            if (old != null && old.fileId == dto.id) {
                store.touch(old.copy(size = dto.size, modified = dto.uploaded, contentType = dto.contentType), gen)
            } else {
                fresh += toEntity(dto, gen)
            }
        }
        if (fresh.isNotEmpty()) store.upsertFiles(fresh)
        return files.size
    }

    companion object {
        fun toEntity(dto: FileDto, gen: Long): MediaFile {
            val parent = MediaTypes.parentOf(dto.name)
            val kind = MediaTypes.kindOf(dto.name, dto.contentType)
            return MediaFile(
                path = dto.name,
                fileId = dto.id,
                name = MediaTypes.nameOf(dto.name),
                parent = parent,
                ext = MediaTypes.extension(dto.name),
                kind = kind.code,
                size = dto.size,
                contentType = dto.contentType,
                modified = dto.uploaded,
                sha1 = dto.sha1,
                syncGen = gen,
                albumKey = MediaTypes.nameOf(parent).ifEmpty { "(root)" },
                artistKey = "",
            )
        }
    }
}
