
package com.example.studentorganizer.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class CourseRepositoryTest {

    private val dao: CourseDao = mock()
    private val repository = CourseRepository(dao)

    private fun createCourse(
        name: String = "Mathematics",
        code: String = "MATH101",
        instructor: String = "Ahmed",
        creditHours: Int = 3
    ) = Course(
        courseName = name,
        courseCode = code,
        instructorName = instructor,
        creditHours = creditHours
    )

    @Test
    fun insertCourseAcceptsValidCourse() = runBlocking {
        val course = createCourse()

        val result = repository.insertCourse(course)

        assertTrue(result)
        verify(dao).insertCourse(course)
    }

    @Test
    fun insertCourseRejectsBlankName() = runBlocking {
        val course = createCourse(name = "   ")

        val result = repository.insertCourse(course)

        assertFalse(result)
        verifyNoInteractions(dao)
    }

    @Test
    fun insertCourseRejectsEmptyName() = runBlocking {
        val course = createCourse(name = "")

        val result = repository.insertCourse(course)

        assertFalse(result)
        verifyNoInteractions(dao)
    }
}
