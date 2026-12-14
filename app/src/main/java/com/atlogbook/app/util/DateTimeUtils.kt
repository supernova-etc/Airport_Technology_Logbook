package com.atlogbook.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateTimeUtils {

    private val PAYLOAD_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun formatMillisForPayload(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), zoneId)
        return dateTime.format(PAYLOAD_FORMATTER)
    }

    fun parsePayloadToMillis(
        dateTimeStr: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        return runCatching {
            LocalDateTime.parse(dateTimeStr.trim(), PAYLOAD_FORMATTER)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    fun calculateOutageHours(startMillis: Long, endMillis: Long): Double {
        return (endMillis - startMillis).toDouble() / 3_600_000.0
    }

    fun formatOutageHoursText(startMillis: Long, endMillis: Long): String {
        val hours = calculateOutageHours(startMillis, endMillis)
        return String.format(Locale.US, "Estimasi Jam Ops.Terputus: %.2f jam", hours)
    }

    /**
     * Combines Material 3 DatePicker UTC midnight millis with local hour/minute
     * into epoch millis in [zoneId].
     */
    fun combineUtcDateAndLocalTime(
        utcDateMillis: Long,
        hour: Int,
        minute: Int,
        second: Int = 0,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val localDate: LocalDate = Instant.ofEpochMilli(utcDateMillis)
            .atZone(ZoneOffset.UTC)
            .toLocalDate()
        val localDateTime = LocalDateTime.of(localDate, LocalTime.of(hour, minute, second))
        return localDateTime.atZone(zoneId).toInstant().toEpochMilli()
    }

    /**
     * Converts a local epochMillis to UTC midnight millis for initializing Material 3 DatePickerState.
     */
    fun toUtcMidnightMillis(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val localDate = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        return localDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    fun extractHourMinute(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Int, Int> {
        val localTime = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalTime()
        return localTime.hour to localTime.minute
    }

    fun utcDateMillisToIsoDate(utcDateMillis: Long): String {
        val localDate = Instant.ofEpochMilli(utcDateMillis).atZone(ZoneOffset.UTC).toLocalDate()
        return localDate.toString() // yyyy-MM-dd
    }

    fun todayIsoDate(zoneId: ZoneId = ZoneId.systemDefault()): String {
        return LocalDate.now(zoneId).toString()
    }

    fun isoDateToUtcMidnightMillis(dateStr: String): Long? {
        return runCatching {
            LocalDate.parse(dateStr.trim()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull()
    }
}

