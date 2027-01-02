package dev.nguekwang.vnitas.data

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.data.local.LocalMedia
import dev.nguekwang.vnitas.playback.MediaItems
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The phone's own files go through the same repository as B2's, so the same players open them. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class LocalMediaTest {
    @get:Rule val tmp = TemporaryFolder()
    private val c get() = ApplicationProvider.getApplicationContext<App>().container

    private fun file(name: String, text: String = name) = File(tmp.root, name).apply { writeText(text) }

    @Test fun listsOneKindOfTheFolderInTheScreensOrder() = runBlocking {
        file("b.mp3", "22"); file("a.mp3", "1"); file(".c.mp3", "333"); file("v.mp4"); File(tmp.root, "dir.mp3").mkdir()
        val q = FileQuery(parent = tmp.root.absolutePath + "/", kinds = setOf(MediaKind.AUDIO))
        assertEquals(listOf("a.mp3", "b.mp3"), c.repository.list(q).map { it.name })
        assertEquals(listOf("b.mp3", "a.mp3"), c.repository.list(q.copy(sort = SortOrder.LARGEST)).map { it.name })
        assertEquals(listOf("b.mp3"), c.repository.list(q.copy(sort = SortOrder.LARGEST, limit = 1)).map { it.name })
        assertEquals(3, c.repository.list(q.copy(hideHelperFiles = false)).size)
    }

    @Test fun queueIsFoundAgainWithoutTheFilesThatAreGone() = runBlocking {
        val song = file("Slack - Ding.mp3")
        val gone = File(tmp.root, "gone.mp3").absolutePath
        assertEquals(listOf(song.absolutePath), c.repository.getMany(listOf(song.absolutePath, gone, "b2/x.mp3")).map { it.path })
        assertNull(c.repository.get(gone))
    }

    @Test fun viewersMoveThroughTheListTheFileWasOpenedFrom() = runBlocking {
        val small = file("a.mp4", "1"); file("b.mp4", "333"); file("c.mp4", "22"); file("d.jpg")
        val q = FileQuery(parent = tmp.root.absolutePath + "/", kinds = setOf(MediaKind.VIDEO), sort = SortOrder.LARGEST)
        val id = dev.nguekwang.vnitas.ui.QueryHolder.put(q)
        // Opened from a list: that list, and where the file is in it (found when the place was not handed over).
        assertEquals(q to 2, dev.nguekwang.vnitas.ui.common.Viewer.list(c, id, 2, small.absolutePath, MediaKind.VIDEO))
        assertEquals(q to 2, dev.nguekwang.vnitas.ui.common.Viewer.list(c, id, -1, small.absolutePath, MediaKind.VIDEO))
        // Opened without a list: the file's folder by name, only its own kind.
        val (folder, at) = dev.nguekwang.vnitas.ui.common.Viewer.list(c, 0, -1, small.absolutePath, MediaKind.VIDEO)
        assertEquals(listOf("a.mp4", "b.mp4", "c.mp4"), c.repository.list(folder).map { it.name })
        assertEquals(0, at)
    }

    @Test fun playsTheFileItselfWithTheSubtitlesBesideIt() = runBlocking {
        val video = file("clip #1 100%.mp4")
        file("clip #1 100%.ja.srt"); file("other.srt")
        val f = LocalMedia.of(video)
        assertEquals(listOf(f.path), c.repository.siblings(f).map { it.path })
        // No B2 key is set here: reaching for B2 would throw.
        val item = MediaItems.playable(c, f, withSubtitles = true)
        val local = item.localConfiguration!!
        assertEquals(video.absolutePath, local.uri.path)
        assertEquals("file", local.uri.scheme)
        assertEquals(listOf("ja"), local.subtitleConfigurations.map { it.language })
        assertEquals(Uri.parse(File(tmp.root, "clip #1 100%.ja.srt").toURI().toString()), local.subtitleConfigurations[0].uri)
    }

    @Test fun positionIsKept() = runBlocking {
        val song = file("long.mp3").absolutePath
        c.repository.savePosition(song, 60_000, 180_000)
        assertEquals(60_000L, c.repository.position(song))
    }
}
