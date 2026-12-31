package dev.nguekwang.vnitas

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class FixedTest {
    @Test
    fun dateTimeIsYearMonthDaySpace24HourWithSeconds() {
        assertEquals("2026-01-02 03:04:05", Fixed.dateTime(LocalDateTime.of(2026, 1, 2, 3, 4, 5)))
        assertEquals("2026-12-31 23:59:59", Fixed.dateTime(LocalDateTime.of(2026, 12, 31, 23, 59, 59)))
    }
}
