package dev.nguekwang.vnitas.data

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.Doc
import dev.nguekwang.vnitas.SaveFolder
import dev.nguekwang.vnitas.Screenshots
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

/** The folder chosen in temperatio is where local:// starts, and the downloads follow it. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class LocalRootTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val storage get() = Environment.getExternalStorageDirectory()

    private fun tree(id: String, authority: String = "com.android.externalstorage.documents"): Uri =
        DocumentsContract.buildTreeDocumentUri(authority, id)

    @After fun reset() {
        StorageAccess.grantedForTest = null
        app.getSharedPreferences("save_folder", 0).edit().clear().commit()
    }

    @Test fun pathOfAChosenFolder() {
        assertEquals(File(storage, "test/sokai"), SaveFolder.fileOf(tree("primary:test/sokai")))
        assertEquals(File("/storage/12AB-34CD/x"), SaveFolder.fileOf(tree("12AB-34CD:x")))
        assertEquals(File("/storage/12AB-34CD"), SaveFolder.fileOf(tree("12AB-34CD:")))
        assertNull(SaveFolder.fileOf(tree("doc=1", "com.google.android.apps.docs.storage")))
    }

    @Test fun localStartsAtTheChosenFolder() {
        assertEquals(storage, StorageAccess.volumes(app).first().root)
        SaveFolder(app).set(File(storage, "test/sokai"))
        assertEquals(listOf(File(storage, "test/sokai")), StorageAccess.volumes(app).map { it.root })
    }

    @Test fun downloadsFollowTheRoot() = runBlocking {
        StorageAccess.grantedForTest = true
        val old = File(storage, "remote/Live/a.mp4").apply { parentFile!!.mkdirs(); writeText("video") }
        val dao = app.container.db.downloads()
        dao.upsert(Download("Live/a.mp4", old.absolutePath, DownloadStatus.DONE, 5, 5, null, 1))
        SaveFolder(app).set(File(storage, "test/sokai"))

        // The root is not there (a memory card that is out): nothing moves, nothing is forgotten.
        DownloadPlace.sync(app, app.container)
        assertEquals(old.absolutePath, dao.get("Live/a.mp4")!!.localPath)

        File(storage, "test/sokai").mkdirs()
        DownloadPlace.sync(app, app.container)
        val moved = File(storage, "test/sokai/remote/Live/a.mp4")
        assertEquals("video", moved.readText())
        assertFalse(old.exists())
        assertEquals(moved.absolutePath, dao.get("Live/a.mp4")!!.localPath)
    }

    /** What is saved goes through plain files: made, listed, moved and deleted without Android's picker. */
    @Test fun savesThroughFilesOfTheChosenFolder() {
        val dir = File(storage, "test/sokai").apply { mkdirs() }
        SaveFolder(app).set(dir)
        // Without the "All files access" switch nothing can be written there: a folder is asked for.
        StorageAccess.grantedForTest = false
        assertNull(SaveFolder(app).uri)
        StorageAccess.grantedForTest = true
        val root = SaveFolder(app).uri!!
        assertEquals(Uri.fromFile(dir), root)
        assertEquals("Internal storage/test/sokai", SaveFolder.label(root))
        val docs = dev.nguekwang.vnitas.Docs
        val event = docs.folder(app, root, SaveFolder.rootDocument(root), "20270102_walk")!!
        assertEquals(event, docs.folder(app, root, root, "20270102_WALK"))
        val shot = docs.create(app, event, "image/jpeg", "20270102_101500.jpg")!!
        app.contentResolver.openOutputStream(shot)!!.use { it.write(byteArrayOf(1, 2, 3)) }
        assertEquals(File(dir, "20270102_walk/20270102_101500.jpg"), File(shot.path!!))
        assertEquals(File(dir, "20270102_walk/20270102_101500 (1).jpg"), File(docs.create(app, event, "image/jpeg", "20270102_101500.jpg")!!.path!!))
        assertEquals(File(dir, "20270102_walk/note.txt"), File(docs.create(app, event, "text/plain", "note")!!.path!!))
        val listed = docs.children(app, root, event).single { it.name == "20270102_101500.jpg" }
        assertEquals("image/jpeg", listed.mime)
        assertEquals(3L, listed.size)
        assertTrue(docs.move(app, listed, root))
        assertEquals(3L, File(dir, "20270102_101500.jpg").length())
        assertFalse(File(shot.path!!).exists())
        assertTrue(docs.delete(app, event))
        assertFalse(File(dir, "20270102_walk").exists())
    }

    /** A folder chosen in Android's picker by an older version stays the root. */
    @Test fun keepsAFolderChosenBefore() {
        app.getSharedPreferences("save_folder", 0).edit().putString("tree_uri", tree("primary:test/sokai").toString()).commit()
        assertEquals(File(storage, "test/sokai"), SaveFolder(app).file)
    }

    @Test fun onlyTheAppsOwnOldCapturesExpire() {
        fun doc(name: String, modified: Long) = Doc(Uri.EMPTY, name, "image/png", modified, 1)
        assertTrue(Screenshots.expired(doc("20261231_172457.png", 10), 100))
        assertTrue(Screenshots.expired(doc("20261231_172457 (1).png", 10), 100))
        assertFalse(Screenshots.expired(doc("20261231_172457.png", 100), 100))
        assertFalse(Screenshots.expired(doc("Screenshot_20261231-172457.png", 10), 100))
        assertFalse(Screenshots.expired(doc("family.jpg", 10), 100))
    }
}
