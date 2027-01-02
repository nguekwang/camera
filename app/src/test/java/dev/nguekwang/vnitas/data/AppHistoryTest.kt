package dev.nguekwang.vnitas.data

import android.os.Environment
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.data.api.ApiJson
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.StorageAccess
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class AppHistoryTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val history get() = app.container.history
    private val shared = File(Environment.getExternalStorageDirectory(), AppHistory.NAME)

    @After fun reset() { StorageAccess.grantedForTest = null }

    /** The version, as the app adds it when it starts (Robolectric cannot tell the access until it is set here). */
    @Before fun started() = runBlocking {
        StorageAccess.grantedForTest = false
        history.addVersion()
    }

    private fun read(f: File): List<HistoryEntry> =
        ApiJson.decodeFromString<List<HistoryEntry>>(f.readText()).filter { it.service != AppHistory.APP }

    @Test fun entriesWaitInTheAppAndJoinLocalOnceAccessIsOn() = runBlocking {
        StorageAccess.grantedForTest = false
        val first = HistoryEntry("B2", "connect", ok = false, account = "media", error = "Bad \"key\"")
        history.add(first)
        assertTrue("\"time\"" in history.file().readText())
        val own = history.file()
        assertEquals(listOf(first), read(own))

        StorageAccess.grantedForTest = true
        val second = HistoryEntry("B2", "sync", ok = true, account = "media", files = 3, removed = 1)
        history.add(second)
        assertEquals(shared, history.file())
        assertEquals(listOf(second, first), history.of(AppHistory.B2))
        assertTrue(history.of(AppHistory.APP).first().account!!.startsWith("v"))
        assertEquals(listOf(first, second), read(shared))
        assertFalse(own.exists())
    }

    @Test fun aFileThatIsNotAHistoryIsSetAside() = runBlocking {
        StorageAccess.grantedForTest = true
        shared.writeText("mine")
        history.add(HistoryEntry("GitHub", "connect", ok = true, account = "me"))
        assertEquals(1, read(shared).size)
        val kept = shared.parentFile!!.listFiles()!!.single { Regex("\\d{8}_\\d{6}\\.json").matches(it.name) }
        assertEquals("mine", kept.readText())
    }

    @Test fun aFailedWriteShows() = runBlocking {
        StorageAccess.grantedForTest = true
        app.container.settings.setSyncResult(1, "")
        File(shared.path + ".tmp").mkdirs()
        assertFalse(history.add(HistoryEntry("GitHub", "connect", ok = true, account = "me")))
        assertEquals("History not saved\nCheck the device storage", app.container.settings.current().lastSyncError)
    }
}
