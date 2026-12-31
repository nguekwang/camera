package dev.nguekwang.vnitas.data

import android.os.Environment
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.data.db.Download
import dev.nguekwang.vnitas.data.db.DownloadStatus
import dev.nguekwang.vnitas.data.local.DownloadPlace
import dev.nguekwang.vnitas.data.local.StorageAccess
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Downloads go to local://remote under the same folders as on B2, and the list follows the files. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class DownloadPlaceTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val dao get() = app.container.db.downloads()

    @After fun reset() { StorageAccess.grantedForTest = null }

    @Test fun sameFoldersAsB2() {
        StorageAccess.grantedForTest = true
        val f = DownloadPlace.target(app, "transaction/20261231_x/IMG 1.jpg")
        assertEquals(File(Environment.getExternalStorageDirectory(), "remote/transaction/20261231_x/IMG 1.jpg"), f)
        // No way out of the folder.
        assertEquals(File(Environment.getExternalStorageDirectory(), "remote/a/b"), DownloadPlace.target(app, "../a/./b"))
    }

    @Test fun syncMovesOldDownloadsAndForgetsDeletedOnes() = runBlocking {
        // An old download under a flattened name in the app's own storage.
        val old = File(app.getExternalFilesDir(null), "downloads/Live_a.mp4").apply { parentFile!!.mkdirs(); writeText("video") }
        dao.upsert(Download("Live/a.mp4", old.absolutePath, DownloadStatus.DONE, 5, 5, null, 1))
        // A download whose file was deleted in local://.
        dao.upsert(Download("Live/gone.mp4", File(app.filesDir, "nothing.mp4").absolutePath, DownloadStatus.DONE, 5, 5, null, 2))
        StorageAccess.grantedForTest = true

        DownloadPlace.sync(app, app.container)

        val moved = File(Environment.getExternalStorageDirectory(), "remote/Live/a.mp4")
        assertTrue(moved.isFile)
        assertEquals("video", moved.readText())
        assertFalse(old.exists())
        assertEquals(moved.absolutePath, dao.get("Live/a.mp4")!!.localPath)
        assertNull(dao.get("Live/gone.mp4"))
    }
}
