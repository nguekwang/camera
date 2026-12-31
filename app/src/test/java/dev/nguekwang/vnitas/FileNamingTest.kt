package dev.nguekwang.vnitas

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** Event folders are YYYY-MM-DD_{name}; file names are YYYYMMDD-HHMMSS.{ext}, with no prefix and no milliseconds. */
class FileNamingTest {
    private val at = LocalDateTime.of(2026, 12, 31, 17, 24, 57, 123_000_000)

    @Test fun eventFolder() = assertEquals("2026-12-31_Event", FileNaming.eventFolder("Event", LocalDate.of(2026, 12, 31)))

    @Test fun fileNames() {
        assertEquals("20261231-172457.jpg", FileNaming.photoName(at))
        assertEquals("20261231-172457.mp4", FileNaming.videoName(at))
        assertEquals("20261231-172457", FileNaming.documentName(at))
        assertEquals("20261231-172457.m4a", FileNaming.audioName(at))
        assertEquals("20261231-172457.jpg", FileNaming.snapName(at))
        assertEquals("20261231-172457.png", FileNaming.creationName("image", "png", at))
    }

    @Test fun unique() {
        val taken = setOf("20261231-172457.jpg", "20261231-172457 (1).jpg")
        assertEquals("20261231-172458.jpg", FileNaming.unique("20261231-172458.jpg") { it in taken })
        assertEquals("20261231-172457 (2).jpg", FileNaming.unique("20261231-172457.jpg") { it in taken })
    }
}
