package com.activitytrace.search

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Conversions between the Material date picker (UTC midnight for a calendar
 * day) and the local-day timestamp range used by the search filters.
 */
object DateRanges {

    /** UTC-midnight millis of the local calendar day containing [localMillis]. */
    fun pickerMillisForLocal(localMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(localMillis)
            .atZone(zone)
            .toLocalDate()
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()

    /** Local-day `[start, end)` range for a date picker selection (UTC midnight). */
    fun dayRangeForPickerMillis(utcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val date: LocalDate = Instant.ofEpochMilli(utcMillis)
            .atZone(ZoneOffset.UTC)
            .toLocalDate()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    /** Short label for a single-day range, or null when it spans more than a day. */
    fun singleDayOf(range: Pair<Long, Long>, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        val startDate = Instant.ofEpochMilli(range.first).atZone(zone).toLocalDate()
        val endDate = Instant.ofEpochMilli(range.second).atZone(zone).toLocalDate()
        return if (endDate == startDate.plusDays(1)) startDate else null
    }
}
