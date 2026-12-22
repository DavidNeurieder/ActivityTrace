package com.activitytrace.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DateRangesTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun `picker millis round trip a local day`() {
        val localStart = LocalDate.of(2026, 12, 22)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

        val picker = DateRanges.pickerMillisForLocal(localStart, zone)
        val range = DateRanges.dayRangeForPickerMillis(picker, zone)

        assertEquals(localStart, range.first)
        assertEquals(
            LocalDate.of(2026, 12, 23).atStartOfDay(zone).toInstant().toEpochMilli(),
            range.second,
        )
    }

    @Test
    fun `single day is recognised and longer ranges are not`() {
        val day = LocalDate.of(2026, 12, 22)
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        assertEquals(day, DateRanges.singleDayOf(start to end, zone))
        assertNull(DateRanges.singleDayOf(start to end + 86_400_000L, zone))
    }
}
