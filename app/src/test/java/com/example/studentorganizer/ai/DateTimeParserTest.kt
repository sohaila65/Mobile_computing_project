package com.example.studentorganizer.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DateTimeParserTest {

    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun parseIsoDateTimeAcceptsValidTimestamp() {
        val millis = DateTimeParser.parseIsoDateTime("2026-12-22T14:30", utc)

        assertNotNull(millis)
        val value = millis!!
        val cal = Calendar.getInstance(utc).apply { timeInMillis = value }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(22, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(14, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, cal.get(Calendar.MINUTE))
        assertEquals("2026-12-22T14:30", DateTimeParser.formatIsoDateTime(value, utc))
    }

    @Test
    fun parseIsoDateTimeRejectsInvalidDateOrFormat() {
        assertNull(DateTimeParser.parseIsoDateTime("2026-02-30T10:00", utc))
        assertNull(DateTimeParser.parseIsoDateTime("2026-12-22 10:00", utc))
        assertNull(DateTimeParser.parseIsoDateTime("tomorrow at 5pm", utc))
        assertNull(DateTimeParser.parseIsoDateTime("2026-12-22T25:00", utc))
        assertNull(DateTimeParser.parseIsoDateTime("2026-12-22T10:00xyz", utc))
    }

    @Test
    fun parseDayOfWeekHandlesFullAndShortNamesCaseInsensitively() {
        assertEquals(Calendar.SUNDAY, DateTimeParser.parseDayOfWeek("Sunday"))
        assertEquals(Calendar.SUNDAY, DateTimeParser.parseDayOfWeek("  sun  "))
        assertEquals(Calendar.WEDNESDAY, DateTimeParser.parseDayOfWeek("WED"))
        assertEquals(Calendar.SATURDAY, DateTimeParser.parseDayOfWeek("saturday"))
        assertNull(DateTimeParser.parseDayOfWeek("funday"))
    }

    @Test
    fun parseClockMinutesValidatesRangeAndEndOfDay() {
        assertEquals(9 * 60 + 15, DateTimeParser.parseClockMinutes("09:15"))
        assertEquals(0, DateTimeParser.parseClockMinutes("0:00"))
        assertNull(DateTimeParser.parseClockMinutes("24:00", allowEndOfDay = false))
        assertEquals(24 * 60, DateTimeParser.parseClockMinutes("24:00", allowEndOfDay = true))
        assertNull(DateTimeParser.parseClockMinutes("12:60"))
        assertNull(DateTimeParser.parseClockMinutes("abc"))
        assertEquals("09:15", DateTimeParser.formatClockMinutes(9 * 60 + 15))
    }
}
