package dev.nguekwang.camera.data

import dev.nguekwang.camera.data.api.FileDto
import dev.nguekwang.camera.data.api.FileListDto
import dev.nguekwang.camera.data.db.Folder
import dev.nguekwang.camera.data.db.MediaFile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class MemStore : SyncStore {
    val files = HashMap<String, MediaFile>()
    val folders = HashMap<String, Folder>()
    var maxBatch = 0
    override suspend fun existing(paths: List<String>) = paths.mapNotNull { files[it] }.associateBy { it.path }
    override suspend fun upsertFiles(files: List<MediaFile>) {
        maxBatch = maxOf(maxBatch, files.size)
        files.forEach { this.files[it.path] = it }
    }
    override suspend fun touch(file: MediaFile, gen: Long) {
        files[file.path] = files.getValue(file.path).copy(syncGen = gen, size = file.size, modified = file.modified)
    }
    override suspend fun upsertFolders(folders: List<Folder>) = folders.forEach { this.folders[it.path] = it }
    override suspend fun deleteFilesOlderThan(gen: Long): Int {
        val old = files.values.filter { it.syncGen < gen }.map { it.path }
        old.forEach { files.remove(it) }
        return old.size
    }
    override suspend fun deleteFoldersOlderThan(gen: Long): Int {
        val old = folders.values.filter { it.syncGen < gen }.map { it.path }
        old.forEach { folders.remove(it) }
        return old.size
    }
}

/** A fake listing that pages like the API (sorted names, "next" = first name of the next page). */
private class FakeBucket(val names: List<Pair<String, String>>) {
    var calls = 0
    var biggestPage = 0
    suspend fun list(start: String?, limit: Int): FileListDto {
        calls++
        val sorted = names.sortedBy { it.first }
        val from = if (start == null) 0 else sorted.indexOfFirst { it.first >= start }
        val page = sorted.drop(from).take(limit)
        biggestPage = maxOf(biggestPage, page.size)
        val next = sorted.getOrNull(from + limit)?.first
        return FileListDto(page.map { FileDto(id = it.second, name = it.first, size = 10, uploaded = 1) }, next)
    }
}

class SyncEngineTest {
    @Test fun mirrorsBucketWithFoldersAndPaging() = runTest {
        val bucket = FakeBucket(listOf("music/a/1.mp3" to "i1", "music/a/2.flac" to "i2", "photos/x.jpg" to "i3", "top.mp4" to "i4", "empty/.bzEmpty" to "i5"))
        val store = MemStore()
        val r = SyncEngine(bucket::list, store, pageSize = 2, batchSize = 1).run(gen = 100)
        assertEquals(setOf("music/a/1.mp3", "music/a/2.flac", "photos/x.jpg", "top.mp4"), store.files.keys)
        assertEquals(setOf("music/", "music/a/", "photos/", "empty/"), store.folders.keys)
        assertEquals("music/", store.folders.getValue("music/a/").parent)
        assertEquals(3, r.pages)
        assertEquals(2, store.files.getValue("music/a/1.mp3").kind) // audio
        assertEquals("a", store.files.getValue("music/a/1.mp3").albumKey)
    }

    @Test fun keepsMetadataOfUnchangedFilesAndRemovesDeletedOnes() = runTest {
        val store = MemStore()
        SyncEngine(FakeBucket(listOf("s.mp3" to "id1", "gone.mp3" to "id2"))::list, store).run(1)
        store.files["s.mp3"] = store.files.getValue("s.mp3").copy(title = "Song", metaState = 1)
        // Second sync: s.mp3 unchanged, gone.mp3 deleted, new.mp3 added.
        SyncEngine(FakeBucket(listOf("s.mp3" to "id1", "new.mp3" to "id3"))::list, store).run(2)
        assertEquals("Song", store.files.getValue("s.mp3").title)
        assertEquals(2L, store.files.getValue("s.mp3").syncGen)
        assertNull(store.files["gone.mp3"])
        assertTrue(store.files.containsKey("new.mp3"))
    }

    @Test fun reuploadUnderSameNameResetsMetadata() = runTest {
        val store = MemStore()
        SyncEngine(FakeBucket(listOf("s.mp3" to "old"))::list, store).run(1)
        store.files["s.mp3"] = store.files.getValue("s.mp3").copy(title = "Old", metaState = 1)
        SyncEngine(FakeBucket(listOf("s.mp3" to "new"))::list, store).run(2)
        assertEquals("new", store.files.getValue("s.mp3").fileId)
        assertNull(store.files.getValue("s.mp3").title)
        assertEquals(0, store.files.getValue("s.mp3").metaState)
    }

    @Test fun hundredThousandFilesAreProcessedPageByPage() = runTest {
        val names = (0 until 100_000).map { "lib/d${it % 50}/f$it.jpg" to "id$it" }
        val bucket = FakeBucket(names)
        val store = MemStore()
        val r = SyncEngine(bucket::list, store, pageSize = 5000, batchSize = 500).run(7)
        assertEquals(100_000, r.files)
        assertEquals(100_000, store.files.size)
        assertEquals(20, r.pages)
        assertTrue("one page at a time", bucket.biggestPage <= 5000)
        assertTrue("written in small batches", store.maxBatch <= 500)
    }

    @Test(expected = IllegalArgumentException::class)
    fun stuckListingIsAnError() = runTest {
        val store = MemStore()
        SyncEngine({ _, _ -> FileListDto(listOf(FileDto(id = "1", name = "a.mp3")), next = "a.mp3") }, store).run(1)
    }
}
