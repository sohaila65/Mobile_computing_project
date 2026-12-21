package com.example.studentorganizer.ai

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure date/time/weekday parsing helpers used by [AgentTools].
 *
 * Kept free of Android dependencies so edge cases can be unit tested directly on the JVM.
 */
object DateTimeParser {

    private val ISO_DATE_TIME_REGEX = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$""")
    private val CLOCK_REGEX = Regex("""^(\d{1,2}):(\d{2})$""")

    private val WEEKDAY_NAMES = mapOf(
        "sunday" to Calendar.SUNDAY,
        "sun" to Calendar.SUNDAY,
        "monday" to Calendar.MONDAY,
        "mon" to Calendar.MONDAY,
        "tuesday" to Calendar.TUESDAY,
        "tue" to Calendar.TUESDAY,
        "tues" to Calendar.TUESDAY,
        "wednesday" to Calendar.WEDNESDAY,
        "wed" to Calendar.WEDNESDAY,
        "thursday" to Calendar.THURSDAY,
        "thu" to Calendar.THURSDAY,
        "thur" to Calendar.THURSDAY,
        "thurs" to Calendar.THURSDAY,
        "friday" to Calendar.FRIDAY,
        "fri" to Calendar.FRIDAY,
        "saturday" to Calendar.SATURDAY,
        "sat" to Calendar.SATURDAY
    )

    private val DAY_LABELS = mapOf(
        Calendar.SUNDAY to "Sunday",
        Calendar.MONDAY to "Monday",
        Calendar.TUESDAY to "Tuesday",
        Calendar.WEDNESDAY to "Wednesday",
        Calendar.THURSDAY to "Thursday",
        Calendar.FRIDAY to "Friday",
        Calendar.SATURDAY to "Saturday"
    )

    /**
     * Parses a strict ISO-8601 local date-time string (`yyyy-MM-dd'T'HH:mm`) into epoch millis.
     * Returns null for malformed strings, trailing junk, or impossible dates (e.g. Feb 30).
     */
    fun parseIsoDateTime(
        raw: String,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val text = raw.trim()
        if (!ISO_DATE_TIME_REGEX.matches(text)) return null

        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ENGLISH).apply {
            isLenient = false
            this.timeZone = timeZone
        }
        val pos = ParsePosition(0)
        val parsed = fmt.parse(text, pos) ?: return null
        if (pos.index != text.length) return null
        return parsed.time
    }

    /** Formats epoch millis as `yyyy-MM-dd'T'HH:mm` for tool JSON responses. */
    fun formatIsoDateTime(
        millis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ENGLISH).apply {
            this.timeZone = timeZone
        }
        return fmt.format(Date(millis))
    }

    /**
     * Parses a weekday name (e.g. "Sunday", "sun") to a `java.util.Calendar` constant (1..7).
     */
    fun parseDayOfWeek(raw: String): Int? =
        WEEKDAY_NAMES[raw.trim().lowercase(Locale.ENGLISH)]

    /** Converts a `Calendar.SUNDAY..Calendar.SATURDAY` constant to its English name. */
    fun dayName(dayOfWeek: Int): String = DAY_LABELS[dayOfWeek] ?: "Unknown"

    /**
     * Parses a 24-hour clock string (`HH:mm`) into minutes since midnight.
     * When [allowEndOfDay] is true, `24:00` is accepted as `1440`.
     */
    fun parseClockMinutes(raw: String, allowEndOfDay: Boolean = false): Int? {
        val match = CLOCK_REGEX.matchEntire(raw.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (minute !in 0..59) return null
        if (allowEndOfDay && hour == 24 && minute == 0) return 24 * 60
        if (hour !in 0..23) return null
        return hour * 60 + minute
    }

    /** Formats minutes since midnight (0..1440) as `HH:mm`. */
    fun formatClockMinutes(minutes: Int): String =
        "%02d:%02d".format(Locale.ENGLISH, minutes / 60, minutes % 60)
}
