
package com.example.studentorganizer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TaskRulesTest {

    private fun createTask(
        title: String = "Study",
        start: Long = 1000L,
        end: Long = 2000L
    ) = Task(
        title = title,
        startMillis = start,
        endMillis = end
    )

    @Test
    fun validateReturnsEmptyTitleForBlankTitle() {
        assertEquals(
            TaskRules.Problem.EMPTY_TITLE,
            TaskRules.validate(createTask(title = "   "))
        )
    }

    @Test
    fun validateReturnsErrorWhenEndIsBeforeStart() {
        assertEquals(
            TaskRules.Problem.END_NOT_AFTER_START,
            TaskRules.validate(createTask(start = 2000L, end = 1000L))
        )
    }

    @Test
    fun validateReturnsErrorWhenEndEqualsStart() {
        assertEquals(
            TaskRules.Problem.END_NOT_AFTER_START,
            TaskRules.validate(createTask(start = 1000L, end = 1000L))
        )
    }

    @Test
    fun validateReturnsNullForValidTask() {
        assertNull(TaskRules.validate(createTask()))
    }

    @Test
    fun withDateReplacesDateAndPreservesTime() {
        val original = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 10, 14, 35, 20)
            set(Calendar.MILLISECOND, 0)
        }

        val result = Calendar.getInstance().apply {
            timeInMillis = TaskRules.withDate(
                original.timeInMillis,
                2026,
                Calendar.MARCH,
                15
            )
        }

        assertEquals(2026, result.get(Calendar.YEAR))
        assertEquals(Calendar.MARCH, result.get(Calendar.MONTH))
        assertEquals(15, result.get(Calendar.DAY_OF_MONTH))
        assertEquals(14, result.get(Calendar.HOUR_OF_DAY))
        assertEquals(35, result.get(Calendar.MINUTE))
    }

    @Test
    fun withTimeReplacesTimeAndClearsSeconds() {
        val original = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 10, 8, 20, 45)
            set(Calendar.MILLISECOND, 500)
        }

        val result = Calendar.getInstance().apply {
            timeInMillis = TaskRules.withTime(
                original.timeInMillis,
                16,
                30
            )
        }

        assertEquals(16, result.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, result.get(Calendar.MINUTE))
        assertEquals(0, result.get(Calendar.SECOND))
        assertEquals(0, result.get(Calendar.MILLISECOND))
    }

    @Test
    fun nextFullHourReturnsNextHour() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 10, 14, 35, 20)
            set(Calendar.MILLISECOND, 500)
        }

        val result = Calendar.getInstance().apply {
            timeInMillis = TaskRules.nextFullHour(now.timeInMillis)
        }

        assertEquals(15, result.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, result.get(Calendar.MINUTE))
        assertEquals(0, result.get(Calendar.SECOND))
        assertEquals(0, result.get(Calendar.MILLISECOND))
    }

    @Test
    fun sameDayReturnsTrueForSameDay() {
        val first = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 10, 8, 0, 0)
        }.timeInMillis

        val second = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 10, 20, 0, 0)
        }.timeInMillis

        assertTrue(TaskRules.sameDay(first, second))
    }

    @Test
    fun sameDayReturnsFalseForDifferentDays() {
        val first = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 10, 23, 0, 0)
        }.timeInMillis

        val second = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 11, 1, 0, 0)
        }.timeInMillis

        assertFalse(TaskRules.sameDay(first, second))
    }
}
