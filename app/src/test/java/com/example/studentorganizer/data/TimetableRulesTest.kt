
package com.example.studentorganizer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableRulesTest {

    private fun entry(
        id: Int = 1,
        day: Int = 1,
        start: Int = 9 * 60,
        end: Int = 10 * 60
    ) = TimetableEntry(
        entryId = id,
        courseId = 1,
        dayOfWeek = day,
        startMinutes = start,
        endMinutes = end
    )

    @Test
    fun validateReturnsNullForValidEntry() {
        assertNull(TimetableRules.validate(entry()))
    }

    @Test
    fun validateReturnsInvalidDayForDayZero() {
        assertEquals(
            TimetableRules.Problem.INVALID_DAY,
            TimetableRules.validate(entry(day = 0))
        )
    }

    @Test
    fun validateReturnsInvalidDayForDayEight() {
        assertEquals(
            TimetableRules.Problem.INVALID_DAY,
            TimetableRules.validate(entry(day = 8))
        )
    }

    @Test
    fun validateReturnsInvalidTimeForNegativeStart() {
        assertEquals(
            TimetableRules.Problem.INVALID_TIME,
            TimetableRules.validate(entry(start = -1))
        )
    }

    @Test
    fun validateReturnsInvalidTimeWhenEndExceedsDay() {
        assertEquals(
            TimetableRules.Problem.INVALID_TIME,
            TimetableRules.validate(entry(end = 1441))
        )
    }

    @Test
    fun validateReturnsEndNotAfterStartWhenTimesAreEqual() {
        assertEquals(
            TimetableRules.Problem.END_NOT_AFTER_START,
            TimetableRules.validate(entry(start = 600, end = 600))
        )
    }

    @Test
    fun validateReturnsEndNotAfterStartWhenEndIsEarlier() {
        assertEquals(
            TimetableRules.Problem.END_NOT_AFTER_START,
            TimetableRules.validate(entry(start = 600, end = 500))
        )
    }

    @Test
    fun overlapsReturnsTrueForIntersectingSessions() {
        val first = entry(id = 1, start = 9 * 60, end = 11 * 60)
        val second = entry(id = 2, start = 10 * 60, end = 12 * 60)

        assertTrue(TimetableRules.overlaps(first, second))
    }

    @Test
    fun overlapsReturnsFalseForDifferentDays() {
        val first = entry(id = 1, day = 1)
        val second = entry(id = 2, day = 2)

        assertFalse(TimetableRules.overlaps(first, second))
    }

    @Test
    fun overlapsReturnsFalseForBackToBackSessions() {
        val first = entry(id = 1, start = 9 * 60, end = 10 * 60)
        val second = entry(id = 2, start = 10 * 60, end = 11 * 60)

        assertFalse(TimetableRules.overlaps(first, second))
    }

    @Test
    fun findConflictReturnsFirstOverlappingEntry() {
        val candidate = entry(id = 3, start = 10 * 60, end = 11 * 60)
        val firstConflict = entry(id = 1, start = 9 * 60, end = 10 * 60 + 30)
        val secondConflict = entry(id = 2, start = 10 * 60 + 15, end = 12 * 60)

        val result = TimetableRules.findConflict(
            candidate,
            listOf(firstConflict, secondConflict)
        )

        assertSame(firstConflict, result)
    }

    @Test
    fun findConflictIgnoresCandidateWithSameId() {
        val candidate = entry(id = 1, start = 9 * 60, end = 11 * 60)
        val sameEntry = entry(id = 1, start = 9 * 60, end = 11 * 60)

        assertNull(
            TimetableRules.findConflict(candidate, listOf(sameEntry))
        )
    }

    @Test
    fun findConflictReturnsNullWhenNoConflictExists() {
        val candidate = entry(id = 1, start = 9 * 60, end = 10 * 60)
        val other = entry(id = 2, start = 10 * 60, end = 11 * 60)

        assertNull(
            TimetableRules.findConflict(candidate, listOf(other))
        )
    }
}
