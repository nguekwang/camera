package dev.nguekwang.vnitas.data

import dev.nguekwang.vnitas.core.UserError
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.data.local.LocalFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String, text: String = path, modified: Long? = null): File =
        File(tmp.root, path).apply {
            parentFile!!.mkdirs()
            writeText(text)
            if (modified != null) setLastModified(modified)
        }

    @Test fun usageCountsEachKindInEveryFolder() {
        val root = tmp.newFolder("usage")
        java.io.File(root, "a.mp4").writeText("12345")
        java.io.File(root, "x/y").mkdirs()
        java.io.File(root, "x/b.mp4").writeText("123")
        java.io.File(root, "x/y/c.txt").writeText("1")
        val usage = LocalFiles.usage(listOf(root, java.io.File(root, "missing"))).associate { it.kind to (it.count to it.bytes) }
        assertEquals(mapOf(1 to (2 to 8L), 0 to (1 to 1L)), usage)
    }

    @Test fun listsFoldersFirstAndHidesDotFiles() {
        file("b.txt"); file("A.txt"); file(".hidden"); File(tmp.root, "z").mkdir()
        assertEquals(listOf("z", "A.txt", "b.txt"), LocalFiles.list(tmp.root, false, SortOrder.NAME).map { it.name })
        assertEquals(4, LocalFiles.list(tmp.root, true, SortOrder.NAME).size)
    }

    @Test fun sortsBySizeAndDate() {
        file("small", "1", 1_000_000L); file("big", "1234567890", 3_000_000L); file("mid", "12345", 2_000_000L)
        assertEquals(listOf("big", "mid", "small"), LocalFiles.list(tmp.root, false, SortOrder.LARGEST).map { it.name })
        assertEquals(listOf("small", "mid", "big"), LocalFiles.list(tmp.root, false, SortOrder.OLDEST).map { it.name })
    }

    @Test fun createsAndRenames() {
        val dir = LocalFiles.createFolder(tmp.root, "new")
        assertTrue(dir.isDirectory)
        assertThrows(UserError::class.java) { LocalFiles.createFolder(tmp.root, "new") }
        assertThrows(UserError::class.java) { LocalFiles.createFolder(tmp.root, "a/b") }
        assertThrows(UserError::class.java) { LocalFiles.createFolder(tmp.root, "..") }
        val f = file("x.jpg")
        file("y.jpg")
        assertThrows(UserError::class.java) { LocalFiles.rename(f, "y.jpg") }
        val r = LocalFiles.rename(f, "z.jpg")
        assertTrue(r.isFile); assertFalse(f.exists())
    }

    @Test fun copyNeverOverwrites() {
        val src = file("in/a.jpg", "one")
        file("out/a.jpg", "two")
        LocalFiles.transfer(listOf(src), File(tmp.root, "out"), move = false)
        assertEquals("two", File(tmp.root, "out/a.jpg").readText())
        assertEquals("one", File(tmp.root, "out/a (1).jpg").readText())
        assertTrue(src.exists())
        // A copy into the same folder gets a new name too.
        LocalFiles.transfer(listOf(src), File(tmp.root, "in"), move = false)
        assertTrue(File(tmp.root, "in/a (1).jpg").exists())
    }

    @Test fun movesFoldersWithEverythingInside() {
        file("album/1.jpg"); file("album/sub/2.jpg")
        File(tmp.root, "dest").mkdir()
        val changed = LocalFiles.transfer(listOf(File(tmp.root, "album")), File(tmp.root, "dest"), move = true)
        assertFalse(File(tmp.root, "album").exists())
        assertTrue(File(tmp.root, "dest/album/sub/2.jpg").isFile)
        // Old and new paths both go to the media scanner.
        assertTrue(changed.any { it.path.endsWith("/album/1.jpg") && !it.path.contains("/dest/") })
        assertTrue(changed.any { it.path.endsWith("/dest/album/1.jpg") })
    }

    @Test fun folderCannotGoInsideItself() {
        file("a/b/c.txt")
        assertThrows(UserError::class.java) {
            LocalFiles.transfer(listOf(File(tmp.root, "a")), File(tmp.root, "a/b"), move = true)
        }
        assertTrue(File(tmp.root, "a/b/c.txt").exists())
    }

    @Test fun moveIntoSameFolderDoesNothing() {
        val f = file("a.txt")
        assertEquals(emptyList<File>(), LocalFiles.transfer(listOf(f), tmp.root, move = true))
        assertTrue(f.exists())
    }

    @Test fun deletesFoldersAndReportsFiles() {
        file("d/1.txt"); file("d/e/2.txt"); val single = file("3.txt")
        val removed = LocalFiles.delete(listOf(File(tmp.root, "d"), single))
        assertEquals(3, removed.size)
        assertFalse(File(tmp.root, "d").exists()); assertFalse(single.exists())
    }

    @Test fun reportsProgress() {
        file("p/a.bin", "x".repeat(1000)); file("p/b.bin", "y".repeat(500))
        File(tmp.root, "q").mkdir()
        var last = 0L to 0L
        LocalFiles.transfer(listOf(File(tmp.root, "p")), File(tmp.root, "q"), move = false) { d, t -> last = d to t }
        assertEquals(1500L to 1500L, last)
    }
}
