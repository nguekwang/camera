package dev.nguekwang.vnitas.data

import android.os.Environment
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.data.api.ApiJson
import dev.nguekwang.vnitas.data.local.ConnectionEntry
import dev.nguekwang.vnitas.data.local.ConnectionHistory
import dev.nguekwang.vnitas.data.local.StorageAccess
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = App::class)
class ConnectionHistoryTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val history get() = app.container.connections
    private val shared = File(Environment.getExternalStorageDirectory(), ConnectionHistory.NAME)

    @After fun reset() { StorageAccess.grantedForTest = null }

    private fun read(f: File): List<ConnectionEntry> = ApiJson.decodeFromString(f.readText())

    @Test fun entriesWaitInTheAppAndJoinLocalOnceAccessIsOn() = runBlocking {
        StorageAccess.grantedForTest = false
        val first = ConnectionEntry("B2", "connect", ok = false, account = "media", error = "Bad \"key\"")
        history.add(first)
        val own = history.file()
        assertEquals(listOf(first), read(own))

        StorageAccess.grantedForTest = true
        val second = ConnectionEntry("B2", "sync", ok = true, account = "media", files = 3, removed = 1)
        history.add(second)
        assertEquals(shared, history.file())
        assertEquals(listOf(first, second), read(shared))
        assertFalse(own.exists())
    }

    @Test fun aFileThatIsNotAHistoryIsSetAside() = runBlocking {
        StorageAccess.grantedForTest = true
        shared.writeText("mine")
        history.add(ConnectionEntry("GitHub", "connect", ok = true, account = "me"))
        assertEquals(1, read(shared).size)
        val kept = shared.parentFile!!.listFiles()!!.single { Regex("\\d{8}_\\d{6}\\.json").matches(it.name) }
        assertEquals("mine", kept.readText())
    }

    @Test fun aFailedWriteShows() = runBlocking {
        StorageAccess.grantedForTest = true
        File(shared.path + ".tmp").mkdirs()
        history.add(ConnectionEntry("GitHub", "connect", ok = true, account = "me"))
        assertEquals("Connection history not saved\nCheck the device storage", app.container.settings.current().lastSyncError)
    }
}
