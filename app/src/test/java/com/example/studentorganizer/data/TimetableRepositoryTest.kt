
package com.example.studentorganizer.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TimetableRepositoryTest {

    private val dao: TimetableDao = mock()
    private val repository = TimetableRepository(dao)

    private fun createEntry(
        id: Int = 0,
        day: Int = 2,
        start: Int = 600,
        end: Int = 660
    ) = TimetableEntry(
        entryId = id,
        courseId = 1,
        dayOfWeek = day,
        startMinutes = start,
        endMinutes = end
    )

    @Test
    fun saveInsertsNewValidEntry() = runBlocking {
        val entry = createEntry()
        whenever(dao.getEntriesForDayOnce(2)).thenReturn(emptyList())

        val result = repository.save(entry)

        assertEquals(SaveResult.Saved, result)
        verify(dao).insertEntry(entry)
    }

    @Test
    fun saveUpdatesExistingValidEntry() = runBlocking {
        val entry = createEntry(id = 5)
        whenever(dao.getEntriesForDayOnce(2)).thenReturn(emptyList())

        val result = repository.save(entry)

        assertEquals(SaveResult.Saved, result)
        verify(dao).updateEntry(entry)
        verify(dao, never()).insertEntry(entry)
    }

    @Test
    fun saveRejectsInvalidDay() = runBlocking {
        val entry = createEntry(day = 8)

        val result = repository.save(entry)

        assertTrue(result is SaveResult.Invalid)
        verify(dao, never()).insertEntry(entry)
        verify(dao, never()).updateEntry(entry)
    }

    @Test
    fun saveRejectsInvalidTime() = runBlocking {
        val entry = createEntry(start = 700, end = 600)

        val result = repository.save(entry)

        assertTrue(result is SaveResult.Invalid)
        verify(dao, never()).insertEntry(entry)
        verify(dao, never()).updateEntry(entry)
    }

    @Test
    fun saveReturnsConflictWhenTimeOverlaps() = runBlocking {
        val existing = createEntry(id = 10, start = 600, end = 660)
        val candidate = createEntry(start = 630, end = 690)

        whenever(dao.getEntriesForDayOnce(2)).thenReturn(listOf(existing))

        val result = repository.save(candidate)

        assertEquals(SaveResult.Conflict(existing), result)
        verify(dao, never()).insertEntry(candidate)
        verify(dao, never()).updateEntry(candidate)
    }

    @Test
    fun deleteCallsDaoDelete() = runBlocking {
        val entry = createEntry(id = 5)

        repository.delete(entry)

        verify(dao).deleteEntry(entry)
    }
}
