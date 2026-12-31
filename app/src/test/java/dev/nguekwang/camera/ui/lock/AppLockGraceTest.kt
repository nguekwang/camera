package dev.nguekwang.camera.ui.lock

import dev.nguekwang.camera.data.work.MovedWorkers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One lock for every tab: it asks again after the app was out of sight, not when moving between its screens. */
class AppLockGraceTest {
    private fun unlocked(): AppLock = AppLock().also { l ->
        // As after a passed fingerprint check.
        AppLock::class.java.getDeclaredField("_locked").apply { isAccessible = true }
            .let { @Suppress("UNCHECKED_CAST") (it.get(l) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value = false }
    }

    @Test fun startsLocked() = assertTrue(AppLock().locked.value)

    @Test fun backAfterLeavingLocks() {
        val lock = unlocked()
        lock.left(now = 1_000L)
        lock.returned(now = 1_000L + AppLock.GRACE_MS)
        assertTrue(lock.locked.value)
    }

    @Test fun backWithinTheGraceStaysOpen() {
        if (AppLock.GRACE_MS == 0L) return
        val lock = unlocked()
        lock.left(now = 1_000L)
        lock.returned(now = 1_000L + AppLock.GRACE_MS - 1)
        assertFalse(lock.locked.value)
    }

    @Test fun movingBetweenScreensIsNotLeaving() {
        val lock = unlocked()
        lock.returned(now = 10_000_000L)
        assertFalse(lock.locked.value)
    }

    @Test fun oldWorkerNamesMoveToTheOnePackage() {
        assertEquals("dev.nguekwang.camera.data.work.SyncWorker", MovedWorkers.moved("dev.nguekwang.media.data.work.SyncWorker"))
        assertEquals("dev.nguekwang.camera.data.work.UploadWorker", MovedWorkers.moved("dev.nguekwang.camera.data.work.UploadWorker"))
        assertEquals(dev.nguekwang.camera.data.work.SyncWorker::class.java.name, MovedWorkers.moved("dev.nguekwang.media.data.work.SyncWorker"))
    }
}
