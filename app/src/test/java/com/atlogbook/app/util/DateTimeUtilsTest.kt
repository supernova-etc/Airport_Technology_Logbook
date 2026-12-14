package com.atlogbook.app.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class DateTimeUtilsTest {

    @Test
    fun `formats epoch millis to yyyy-MM-dd HH mm ss`() {
        val zone = ZoneId.of("Asia/Makassar")
        val millis = DateTimeUtils.combineUtcDateAndLocalTime(
            utcDateMillis = 1_733_529_600_000L, // 2024-12-07 00:00:00 UTC
            hour = 14,
            minute = 30,
            second = 5,
            zoneId = zone
        )
        assertEquals("2024-12-07 14:30:05", DateTimeUtils.formatMillisForPayload(millis, zone))
    }

    @Test
    fun `calculates outage hours accurately`() {
        val start = 1_000_000_000L
        val end = start + 5_400_000L // 1.5 hours
        assertEquals(1.5, DateTimeUtils.calculateOutageHours(start, end), 0.0001)
        assertEquals(
            "Estimasi Jam Ops.Terputus: 1.50 jam",
            DateTimeUtils.formatOutageHoursText(start, end)
        )
    }

    @Test
    fun `toUtcMidnightMillis preserves local date across timezones`() {
        val zone = ZoneOffset.ofHours(8)
        val localMillis = DateTimeUtils.combineUtcDateAndLocalTime(
            utcDateMillis = 1_733_529_600_000L,
            hour = 23,
            minute = 45,
            zoneId = zone
        )
        assertEquals(1_733_529_600_000L, DateTimeUtils.toUtcMidnightMillis(localMillis, zone))
    }

    @Test
    fun `converts iso date and utc midnight millis round-trip`() {
        val millis = DateTimeUtils.isoDateToUtcMidnightMillis("2026-12-14")
        assertEquals("2026-12-14", DateTimeUtils.utcDateMillisToIsoDate(millis!!))
    }
}

