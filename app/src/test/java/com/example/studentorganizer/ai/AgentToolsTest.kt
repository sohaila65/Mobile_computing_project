package com.example.studentorganizer.ai

import com.example.studentorganizer.data.Course
import com.example.studentorganizer.data.CourseDao
import com.example.studentorganizer.data.Task
import com.example.studentorganizer.data.TaskDao
import com.example.studentorganizer.data.TaskRepository
import com.example.studentorganizer.data.TimetableDao
import com.example.studentorganizer.data.TimetableEntry
import com.example.studentorganizer.data.TimetableRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.util.Calendar
import java.util.TimeZone

class AgentToolsTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val fixedNow = Calendar.getInstance(utc).apply {
        set(2026, Calendar.DECEMBER, 21, 10, 30, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private val taskDao: TaskDao = mock()
    private val courseDao: CourseDao = mock()
    private val timetableDao: TimetableDao = mock()
    private val taskRepository = TaskRepository(taskDao)
    private val timetableRepository = TimetableRepository(timetableDao)

    private val tools = AgentTools(
        taskRepository = taskRepository,
        taskDao = taskDao,
        courseDao = courseDao,
        timetableRepository = timetableRepository,
        timetableDao = timetableDao,
        clock = { fixedNow },
        timeZone = utc
    )

    private val mathCourse = Course(1, "Mathematics", "MATH101", "Dr. Ahmed", 3)
    private val physicsCourse = Course(2, "Physics", "PHYS101", "Dr. Sara", 4)
    private val algorithmsCourse = Course(3, "Algorithms", "CS301", "Dr. Omar", 3)

    private fun sampleTask(
        id: Int = 10,
        title: String = "Physics Quiz",
        courseId: Int? = 2,
        start: Long = DateTimeParser.parseIsoDateTime("2026-12-22T09:00", utc)!!,
        end: Long = DateTimeParser.parseIsoDateTime("2026-12-22T11:00", utc)!!,
        completed: Boolean = false
    ) = Task(
        taskId = id,
        title = title,
        courseId = courseId,
        startMillis = start,
        endMillis = end,
        isCompleted = completed
    )

    @Test
    fun riskClassificationMatchesSafetyPolicy() {
        assertEquals(ToolRisk.READ_ONLY, AgentTools.riskOf(ToolDeclarations.GET_TASKS))
        assertEquals(ToolRisk.READ_ONLY, AgentTools.riskOf(ToolDeclarations.GET_COURSES))
        assertEquals(ToolRisk.READ_ONLY, AgentTools.riskOf(ToolDeclarations.GET_TIMETABLE))
        assertEquals(ToolRisk.REVERSIBLE, AgentTools.riskOf(ToolDeclarations.ADD_TASK))
        assertEquals(ToolRisk.REVERSIBLE, AgentTools.riskOf(ToolDeclarations.COMPLETE_TASK))
        assertEquals(ToolRisk.REVERSIBLE, AgentTools.riskOf(ToolDeclarations.ADD_TIMETABLE_ENTRY))
        assertEquals(ToolRisk.HIGH, AgentTools.riskOf(ToolDeclarations.DELETE_TASK))
        assertEquals(ToolRisk.READ_ONLY, AgentTools.riskOf("unknown_tool"))
    }

    @Test
    fun resolveCourseHandlesCaseInsensitiveAndAmbiguousMatches() {
        val csCourses = listOf(
            Course(1, "Computer Networks", "CS201", "A", 3),
            Course(2, "Computer Architecture", "CS202", "B", 3)
        )

        val exact = AgentTools.resolveCourse("  cs201 ", csCourses)
        assertTrue(exact is CourseResolution.Found)
        assertEquals(1, (exact as CourseResolution.Found).course.courseId)

        val ambiguous = AgentTools.resolveCourse("computer", csCourses)
        assertTrue(ambiguous is CourseResolution.Ambiguous)

        val missing = AgentTools.resolveCourse("History", csCourses)
        assertTrue(missing is CourseResolution.NotFound)
    }

    @Test
    fun addTaskValidSavesWithDefaultStartAtNextFullHour() = runBlocking {
        whenever(courseDao.getAllCourses()).thenReturn(flowOf(listOf(mathCourse, physicsCourse)))
        whenever(taskDao.getAllTasks()).thenReturn(flowOf(emptyList()))

        val args = JSONObject()
            .put("title", "Read chapter 4")
            .put("end", "2026-12-22T18:00")
            .put("course", "  mathematics ")

        val result = tools.execute(ToolDeclarations.ADD_TASK, args)

        assertFalse(result.isError)
        val captor = argumentCaptor<Task>()
        verify(taskDao).insertTask(captor.capture())
        val inserted = captor.firstValue
        assertEquals("Read chapter 4", inserted.title)
        assertEquals(1, inserted.courseId)
        assertEquals("2026-12-21T11:00", DateTimeParser.formatIsoDateTime(inserted.startMillis, utc))
        assertEquals("2026-12-22T18:00", DateTimeParser.formatIsoDateTime(inserted.endMillis, utc))
    }

    @Test
    fun addTaskRejectsBlankTitleAndWritesNothing() = runBlocking {
        val args = JSONObject()
            .put("title", "   ")
            .put("end", "2026-12-22T18:00")

        val result = tools.execute(ToolDeclarations.ADD_TASK, args)

        assertTrue(result.isError)
        assertTrue(JSONObject(result.json).has("error"))
        verifyNoInteractions(taskDao)
    }

    @Test
    fun addTaskRejectsEndNotAfterStartAndWritesNothing() = runBlocking {
        val args = JSONObject()
            .put("title", "Lab report")
            .put("start", "2026-12-22T18:00")
            .put("end", "2026-12-22T17:00")

        val result = tools.execute(ToolDeclarations.ADD_TASK, args)

        assertTrue(result.isError)
        assertTrue(JSONObject(result.json).getString("error").contains("after", ignoreCase = true))
        verifyNoInteractions(taskDao)
    }

    @Test
    fun addTaskRejectsUnknownCourseAndListsValidNames() = runBlocking {
        whenever(courseDao.getAllCourses()).thenReturn(flowOf(listOf(mathCourse, physicsCourse)))

        val args = JSONObject()
            .put("title", "Essay")
            .put("end", "2026-12-22T18:00")
            .put("course", "Biology")

        val result = tools.execute(ToolDeclarations.ADD_TASK, args)

        assertTrue(result.isError)
        val error = JSONObject(result.json).getString("error")
        assertTrue(error.contains("Mathematics"))
        assertTrue(error.contains("Physics"))
        verify(taskDao, never()).insertTask(any())
    }

    @Test
    fun addTaskRejectsMissingEndDate() = runBlocking {
        val args = JSONObject().put("title", "Assignment")

        val result = tools.execute(ToolDeclarations.ADD_TASK, args)

        assertTrue(result.isError)
        verifyNoInteractions(taskDao)
    }

    @Test
    fun completeTaskUpdatesCompletionAndProvidesUndo() = runBlocking {
        val task = sampleTask(id = 7, title = "Algorithms Report", courseId = 3, completed = false)
        whenever(taskDao.getAllTasks()).thenReturn(flowOf(listOf(task)))

        val result = tools.execute(
            ToolDeclarations.COMPLETE_TASK,
            JSONObject().put("taskId", 7).put("completed", true)
        )

        assertFalse(result.isError)
        verify(taskDao).updateTask(task.copy(isCompleted = true))
        assertEquals(
            UndoAction.RestoreTaskCompleted(task.copy(isCompleted = true), previousCompleted = false),
            result.undoAction
        )
    }

    @Test
    fun deleteTaskRequiresConfirmationAndDoesNothingWhenDeclined() = runBlocking {
        val task = sampleTask(id = 12, title = "Physics Quiz", courseId = 2)
        whenever(taskDao.getAllTasks()).thenReturn(flowOf(listOf(task)))
        whenever(courseDao.getAllCourses()).thenReturn(flowOf(listOf(physicsCourse)))

        val fakeClient = object : AiModelClient {
            var step = 0
            override suspend fun generateWithTools(
                systemPrompt: String,
                contents: org.json.JSONArray,
                tools: org.json.JSONArray
            ): AgentModelResult {
                step++
                return if (step == 1) {
                    val callJson = JSONObject()
                        .put("role", "model")
                        .put(
                            "parts",
                            org.json.JSONArray().put(
                                JSONObject().put(
                                    "functionCall",
                                    JSONObject()
                                        .put("name", ToolDeclarations.DELETE_TASK)
                                        .put("args", JSONObject().put("taskId", 12))
                                )
                            )
                        )
                    AgentModelResult.Success(
                        rawContent = callJson,
                        text = "",
                        functionCalls = listOf(
                            FunctionCall(ToolDeclarations.DELETE_TASK, JSONObject().put("taskId", 12))
                        )
                    )
                } else {
                    AgentModelResult.Success(
                        rawContent = JSONObject().put("role", "model"),
                        text = "Okay, I didn't delete it.",
                        functionCalls = emptyList()
                    )
                }
            }
        }

        val runner = AgentRunner(fakeClient, tools)
        var confirmPrompt: String? = null
        val outcome = runner.run(
            systemPrompt = "sys",
            historyTurns = listOf(ChatTurn(true, "Delete the physics quiz")),
            confirm = { summary ->
                confirmPrompt = summary
                false
            }
        )

        assertTrue(confirmPrompt!!.contains("Physics Quiz"))
        assertTrue(outcome is AgentRunner.Outcome.Answer)
        verify(taskDao, never()).deleteTask(any())
    }

    @Test
    fun addTimetableEntryReportsConflictWithoutSaving() = runBlocking {
        whenever(courseDao.getAllCourses()).thenReturn(flowOf(listOf(mathCourse, algorithmsCourse)))
        whenever(timetableDao.getEntriesForDayOnce(Calendar.SUNDAY)).thenReturn(
            listOf(TimetableEntry(entryId = 5, courseId = 1, dayOfWeek = Calendar.SUNDAY, startMinutes = 540, endMinutes = 630))
        )

        val result = tools.execute(
            ToolDeclarations.ADD_TIMETABLE_ENTRY,
            JSONObject()
                .put("course", "Algorithms")
                .put("day", "Sunday")
                .put("startTime", "10:00")
                .put("endTime", "11:00")
        )

        assertTrue(result.isError)
        assertTrue(JSONObject(result.json).getString("error").contains("Mathematics"))
        verify(timetableDao, never()).insertEntry(any())
    }
}
