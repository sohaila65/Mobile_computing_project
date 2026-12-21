package com.example.studentorganizer.ai

import com.example.studentorganizer.data.Course
import com.example.studentorganizer.data.CourseDao
import com.example.studentorganizer.data.TaskDao
import com.example.studentorganizer.data.TaskRepository
import com.example.studentorganizer.data.TimetableDao
import com.example.studentorganizer.data.TimetableRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class AgentRunnerTest {

    private val taskDao: TaskDao = mock()
    private val courseDao: CourseDao = mock()
    private val timetableDao: TimetableDao = mock()
    private val tools = AgentTools(
        taskRepository = TaskRepository(taskDao),
        taskDao = taskDao,
        courseDao = courseDao,
        timetableRepository = TimetableRepository(timetableDao),
        timetableDao = timetableDao
    )

    private fun toolCallResult(name: String, args: JSONObject, signature: String? = null): AgentModelResult.Success {
        val part = JSONObject().put(
            "functionCall",
            JSONObject().put("name", name).put("args", JSONObject(args.toString()))
        )
        if (signature != null) part.put("thoughtSignature", signature)
        val raw = JSONObject().put("role", "model").put("parts", JSONArray().put(part))
        return AgentModelResult.Success(
            rawContent = raw,
            text = "",
            functionCalls = listOf(FunctionCall(name = name, args = args))
        )
    }

    private fun textResult(text: String) = AgentModelResult.Success(
        rawContent = JSONObject()
            .put("role", "model")
            .put("parts", JSONArray().put(JSONObject().put("text", text))),
        text = text,
        functionCalls = emptyList()
    )

    @Test
    fun runExecutesToolAppendsHistoryAndReturnsFinalAnswer() = runBlocking {
        whenever(courseDao.getAllCourses()).thenReturn(
            flowOf(listOf(Course(1, "Algorithms", "CS301", "Dr. Omar", 3)))
        )

        val capturedContents = mutableListOf<String>()
        val fakeClient = object : AiModelClient {
            var calls = 0
            override suspend fun generateWithTools(
                systemPrompt: String,
                contents: JSONArray,
                tools: JSONArray
            ): AgentModelResult {
                capturedContents += contents.toString()
                calls++
                return if (calls == 1) {
                    toolCallResult(ToolDeclarations.GET_COURSES, JSONObject(), signature = "sig-abc")
                } else {
                    textResult("You are enrolled in Algorithms (CS301).")
                }
            }
        }

        val logged = mutableListOf<ActionLogEntry>()
        val runner = AgentRunner(fakeClient, tools)
        val outcome = runner.run(
            systemPrompt = "sys",
            historyTurns = listOf(ChatTurn(true, "Show my courses")),
            confirm = { false },
            onToolFinished = { entry, _ -> logged += entry }
        )

        assertEquals(AgentRunner.Outcome.Answer("You are enrolled in Algorithms (CS301)."), outcome)
        assertEquals(1, logged.size)
        assertEquals(ToolDeclarations.GET_COURSES, logged[0].toolName)

        // Second request must contain: user -> model(functionCall w/ thoughtSignature) -> user(functionResponse).
        val secondTurnContents = JSONArray(capturedContents[1])
        assertEquals(3, secondTurnContents.length())
        assertEquals("user", secondTurnContents.getJSONObject(0).getString("role"))
        assertEquals("model", secondTurnContents.getJSONObject(1).getString("role"))
        assertEquals(
            "sig-abc",
            secondTurnContents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("thoughtSignature")
        )
        assertEquals("user", secondTurnContents.getJSONObject(2).getString("role"))
        assertTrue(
            secondTurnContents.getJSONObject(2).getJSONArray("parts").getJSONObject(0).has("functionResponse")
        )
    }

    @Test
    fun runAbortsWhenSameToolCallRepeatsConsecutively() = runBlocking {
        whenever(courseDao.getAllCourses()).thenReturn(flowOf(emptyList()))
        whenever(taskDao.getAllTasks()).thenReturn(flowOf(emptyList()))

        val fakeClient = object : AiModelClient {
            override suspend fun generateWithTools(
                systemPrompt: String,
                contents: JSONArray,
                tools: JSONArray
            ): AgentModelResult =
                toolCallResult(ToolDeclarations.GET_TASKS, JSONObject().put("filter", "open"))
        }

        val runner = AgentRunner(fakeClient, tools, maxSteps = 8)
        val outcome = runner.run(
            systemPrompt = "sys",
            historyTurns = listOf(ChatTurn(true, "Check tasks")),
            confirm = { true }
        )

        assertEquals(AgentRunner.Outcome.Failed(AiError.AGENT_REPEATED_CALL), outcome)
    }

    @Test
    fun runFailsWhenMaxStepsExceeded() = runBlocking {
        whenever(courseDao.getAllCourses()).thenReturn(flowOf(emptyList()))
        whenever(taskDao.getAllTasks()).thenReturn(flowOf(emptyList()))
        whenever(timetableDao.getAllEntries()).thenReturn(flowOf(emptyList()))

        val rotatingCalls = listOf(
            ToolDeclarations.GET_COURSES to JSONObject(),
            ToolDeclarations.GET_TIMETABLE to JSONObject(),
            ToolDeclarations.GET_TASKS to JSONObject().put("filter", "open")
        )
        val fakeClient = object : AiModelClient {
            var idx = 0
            override suspend fun generateWithTools(
                systemPrompt: String,
                contents: JSONArray,
                tools: JSONArray
            ): AgentModelResult {
                val (name, args) = rotatingCalls[idx % rotatingCalls.size]
                idx++
                return toolCallResult(name, args)
            }
        }

        val runner = AgentRunner(fakeClient, tools, maxSteps = 3)
        val outcome = runner.run(
            systemPrompt = "sys",
            historyTurns = listOf(ChatTurn(true, "Loop forever")),
            confirm = { true }
        )

        assertEquals(AgentRunner.Outcome.Failed(AiError.AGENT_MAX_STEPS), outcome)
    }

    @Test
    fun runPropagatesModelClientErrors() = runBlocking {
        val fakeClient = object : AiModelClient {
            override suspend fun generateWithTools(
                systemPrompt: String,
                contents: JSONArray,
                tools: JSONArray
            ): AgentModelResult = AgentModelResult.Failure(AiError.RATE_LIMIT)
        }

        val runner = AgentRunner(fakeClient, tools)
        val outcome = runner.run(
            systemPrompt = "sys",
            historyTurns = listOf(ChatTurn(true, "Hi")),
            confirm = { false }
        )

        assertEquals(AgentRunner.Outcome.Failed(AiError.RATE_LIMIT), outcome)
    }
}
