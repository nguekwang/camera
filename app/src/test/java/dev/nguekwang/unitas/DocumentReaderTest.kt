package dev.nguekwang.unitas

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentReaderTest {
    @Test
    fun tidyTrimsLinesAndEnds() {
        assertEquals("請求書\nNo. 123\n\n合計 1,000円", DocumentReader.tidy("\n  請求書 \nNo. 123\n \n合計 1,000円  \n\n"))
    }

    @Test
    fun tidyKeepsEmptyAsEmpty() {
        assertEquals("", DocumentReader.tidy(""))
    }

    @Test
    fun documentNameSharesOneStampForPictureAndText() {
        val now = LocalDateTime.of(2026, 12, 31, 11, 40, 5, 123_000_000)
        assertEquals("DOC_20261231_114005_123", FileNaming.documentName(now))
    }
}
