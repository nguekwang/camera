package dev.nguekwang.vnitas

import dev.nguekwang.vnitas.image.trimOldest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Saved video thumbnails stay under their limit: the ones used longest ago go first. */
class TrimOldestTest {
    @get:Rule val dir = TemporaryFolder()

    private fun thumb(name: String, usedAt: Long) = File(dir.root, name).apply {
        writeBytes(ByteArray(10))
        setLastModified(usedAt)
    }

    private fun names() = dir.root.list()!!.sorted()

    @Test fun removesTheOldestOverTheLimit() {
        thumb("new.jpg", 3_000_000); thumb("old.jpg", 1_000_000); thumb("mid.jpg", 2_000_000)
        trimOldest(dir.root, 20)
        assertEquals(listOf("mid.jpg", "new.jpg"), names())
    }

    @Test fun keepsAllWithinTheLimitAndFilesBeingWritten() {
        thumb("a.jpg", 1_000_000); thumb("b.jpg.tmp", 1_000)
        trimOldest(dir.root, 10)
        assertEquals(listOf("a.jpg", "b.jpg.tmp"), names())
    }
}
