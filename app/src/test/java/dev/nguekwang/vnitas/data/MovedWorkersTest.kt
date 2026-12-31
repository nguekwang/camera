package dev.nguekwang.vnitas.data

import dev.nguekwang.vnitas.data.work.MovedWorkers
import org.junit.Assert.assertEquals
import org.junit.Test

/** Work queued by older versions is stored under dev.nguekwang.media, dev.nguekwang.camera or dev.nguekwang.unitas names. */
class MovedWorkersTest {
    @Test fun oldWorkerNamesMoveToTheOnePackage() {
        assertEquals(dev.nguekwang.vnitas.data.work.SyncWorker::class.java.name, MovedWorkers.moved("dev.nguekwang.media.data.work.SyncWorker"))
        assertEquals(dev.nguekwang.vnitas.data.work.SyncWorker::class.java.name, MovedWorkers.moved("dev.nguekwang.camera.data.work.SyncWorker"))
        assertEquals(dev.nguekwang.vnitas.data.work.SyncWorker::class.java.name, MovedWorkers.moved("dev.nguekwang.unitas.data.work.SyncWorker"))
        assertEquals("dev.nguekwang.vnitas.data.work.UploadWorker", MovedWorkers.moved("dev.nguekwang.vnitas.data.work.UploadWorker"))
        assertEquals("androidx.work.impl.workers.ConstraintTrackingWorker", MovedWorkers.moved("androidx.work.impl.workers.ConstraintTrackingWorker"))
    }
}
