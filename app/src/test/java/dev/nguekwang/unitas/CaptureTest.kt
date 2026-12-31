package dev.nguekwang.unitas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    @Test fun videoSizeKeepsShapeAndShortSideAtMost1080() {
        assertEquals(1072 to 2400, CaptureRecorder.videoSize(1440, 3200))
        assertEquals(1072 to 2336, CaptureRecorder.videoSize(1080, 2340))
        assertEquals(720 to 1280, CaptureRecorder.videoSize(720, 1280))
    }

    @Test fun videoSizeIsMultipleOf16() {
        val (w, h) = CaptureRecorder.videoSize(1179, 2556)
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
    }

    @Test fun screenshotFolderHoldsPicturesRecordingsAndCaptures() {
        assertTrue(Screenshots.isCapture("image/png"))
        assertTrue(Screenshots.isCapture("video/mp4"))
        assertTrue(Screenshots.isCapture("audio/mp4"))
        assertFalse(Screenshots.isCapture("application/pdf"))
    }

    @Test fun captureNames() {
        val t = java.time.LocalDateTime.of(2026, 12, 31, 9, 5, 7, 123_000_000)
        assertEquals("SCR_20261231_090507_123.mp4", FileNaming.screenRecordName(t))
        assertEquals("CAP_20261231_090507_123.m4a", FileNaming.audioCaptureName(t))
    }
}
