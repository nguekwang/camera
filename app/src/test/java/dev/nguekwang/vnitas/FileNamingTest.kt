package dev.nguekwang.vnitas

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** Folder and file names carry the date as YYYY-MM-DD (AGENTS.md); the time is HH-MM-SS, with no prefix such as IMG_. */
class FileNamingTest {
    private val at = LocalDateTime.of(2026, 12, 31, 17, 24, 57, 123_000_000)

    @Test fun eventFolder() = assertEquals("2026-12-31_Event", FileNaming.eventFolder("Event", LocalDate.of(2026, 12, 31)))

    @Test fun fileNames() {
        assertEquals("2026-12-31_17-24-57_123.jpg", FileNaming.photoName(at))
        assertEquals("2026-12-31_17-24-57_123.mp4", FileNaming.videoName(at))
        assertEquals("2026-12-31_17-24-57_123", FileNaming.documentName(at))
        assertEquals("2026-12-31_17-24-57_123.m4a", FileNaming.audioName(at))
        assertEquals("2026-12-31_17-24-57_123.jpg", FileNaming.snapName(at))
        assertEquals("2026-12-31_17-24-57_123.png", FileNaming.creationName("image", "png", at))
    }
}
