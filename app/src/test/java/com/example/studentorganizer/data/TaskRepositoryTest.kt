
package com.example.studentorganizer.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class TaskRepositoryTest {

    private val dao: TaskDao = mock()
    private val repository = TaskRepository(dao)

    private fun createTask(
        id: Int = 0,
        title: String = "Study",
        start: Long = 1000L,
        end: Long = 2000L,
        completed: Boolean = false
    ) = Task(
        taskId = id,
        title = title,
        startMillis = start,
        endMillis = end,
        isCompleted = completed
    )

    @Test
    fun saveInsertsNewValidTask() = runBlocking {
        val task = createTask()

        val result = repository.save(task)

        assertTrue(result)
        verify(dao).insertTask(task)
        verify(dao, never()).updateTask(task)
    }

    @Test
    fun saveUpdatesExistingValidTask() = runBlocking {
        val task = createTask(id = 5)

        val result = repository.save(task)

        assertTrue(result)
        verify(dao).updateTask(task)
        verify(dao, never()).insertTask(task)
    }

    @Test
    fun saveRejectsTaskWithBlankTitle() = runBlocking {
        val task = createTask(title = "   ")

        val result = repository.save(task)

        assertFalse(result)
        verifyNoInteractions(dao)
    }

    @Test
    fun saveRejectsTaskWithInvalidTime() = runBlocking {
        val task = createTask(start = 2000L, end = 1000L)

        val result = repository.save(task)

        assertFalse(result)
        verifyNoInteractions(dao)
    }

    @Test
    fun deleteCallsDaoDelete() = runBlocking {
        val task = createTask(id = 5)

        repository.delete(task)

        verify(dao).deleteTask(task)
    }

    @Test
    fun setCompletedUpdatesTaskWithNewCompletionStatus() = runBlocking {
        val task = createTask(id = 5, completed = false)

        repository.setCompleted(task, true)

        verify(dao).updateTask(task.copy(isCompleted = true))
    }
}
