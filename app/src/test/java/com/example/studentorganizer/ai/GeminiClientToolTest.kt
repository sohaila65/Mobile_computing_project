package com.example.studentorganizer.ai

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiClientToolTest {

    @Test
    fun buildToolRequestBodyIncludesToolsAndContents() {
        val contents = GeminiClient.turnsToContents(listOf(ChatTurn(true, "List my tasks")))
        val tools = ToolDeclarations.buildTools()

        val json = JSONObject(GeminiClient.buildToolRequestBody("System prompt", contents, tools))

        assertTrue(json.has("system_instruction"))
        assertEquals(1, json.getJSONArray("contents").length())
        assertEquals("user", json.getJSONArray("contents").getJSONObject(0).getString("role"))

        val declarations = json.getJSONArray("tools")
            .getJSONObject(0)
            .getJSONArray("functionDeclarations")
        val names = (0 until declarations.length()).map { declarations.getJSONObject(it).getString("name") }
        assertTrue(ToolDeclarations.GET_TASKS in names)
        assertTrue(ToolDeclarations.ADD_TASK in names)
        assertTrue(ToolDeclarations.COMPLETE_TASK in names)
        assertTrue(ToolDeclarations.DELETE_TASK in names)
        assertTrue(ToolDeclarations.GET_COURSES in names)
        assertTrue(ToolDeclarations.GET_TIMETABLE in names)
        assertTrue(ToolDeclarations.ADD_TIMETABLE_ENTRY in names)
    }

    @Test
    fun parseToolResponsePreservesRawContentAndThoughtSignature() {
        val body = JSONObject()
            .put(
                "candidates",
                JSONArray().put(
                    JSONObject()
                        .put("finishReason", "STOP")
                        .put(
                            "content",
                            JSONObject()
                                .put("role", "model")
                                .put(
                                    "parts",
                                    JSONArray()
                                        .put(
                                            JSONObject()
                                                .put("thought", true)
                                                .put("text", "internal reasoning")
                                        )
                                        .put(
                                            JSONObject()
                                                .put("thoughtSignature", "sig-123")
                                                .put(
                                                    "functionCall",
                                                    JSONObject()
                                                        .put("id", "call-1")
                                                        .put("name", "get_tasks")
                                                        .put("args", JSONObject().put("filter", "open"))
                                                )
                                        )
                                )
                        )
                )
            )
            .toString()

        val parsed = GeminiClient.parseToolResponse(body)

        assertTrue(parsed is AgentModelResult.Success)
        val success = parsed as AgentModelResult.Success
        assertEquals("", success.text)
        assertEquals(1, success.functionCalls.size)
        assertEquals("get_tasks", success.functionCalls[0].name)
        assertEquals("call-1", success.functionCalls[0].id)
        assertEquals("open", success.functionCalls[0].args.getString("filter"))

        // Raw content must retain thought parts and thoughtSignature unchanged.
        val rawParts = success.rawContent.getJSONArray("parts")
        assertEquals(2, rawParts.length())
        assertEquals("sig-123", rawParts.getJSONObject(1).getString("thoughtSignature"))
    }

    @Test
    fun buildFunctionResponseContentUsesUserRoleAndEchoesId() {
        val call = FunctionCall(name = "get_tasks", args = JSONObject().put("filter", "open"), id = "call-9")
        val result = ToolResult(json = """{"count":2,"tasks":[]}""", summary = "Found 2 task(s)")

        val content = GeminiClient.buildFunctionResponseContent(listOf(call to result))

        assertEquals("user", content.getString("role"))
        val fnResp = content.getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse")
        assertEquals("get_tasks", fnResp.getString("name"))
        assertEquals("call-9", fnResp.getString("id"))
        assertEquals(2, fnResp.getJSONObject("response").getInt("count"))
    }
}
