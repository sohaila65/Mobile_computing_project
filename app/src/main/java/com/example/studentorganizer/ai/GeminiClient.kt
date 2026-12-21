package com.example.studentorganizer.ai

import com.example.studentorganizer.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * Settings for the Gemini API.
 *
 * The key is NOT hard-coded here: it is read at build time from `local.properties`
 * (GEMINI_API_KEY=...) and exposed through BuildConfig. See README / local.properties.example.
 */
object GeminiConfig {
    const val PLACEHOLDER_KEY = "YOUR_GEMINI_API_KEY_HERE"

    /** Change this one line to use another Gemini model. */
    const val MODEL = "gemini-3.5-flash-lite"

    const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    const val TEMPERATURE = 0.7
    const val MAX_OUTPUT_TOKENS = 2048

    val apiKey: String get() = BuildConfig.GEMINI_API_KEY.trim()
    val isConfigured: Boolean get() = apiKey.isNotEmpty() && apiKey != PLACEHOLDER_KEY
}

/** Abstraction over [GeminiClient] so [AgentRunner] can be tested with a fake client. */
interface AiModelClient {
    suspend fun generateWithTools(
        systemPrompt: String,
        contents: JSONArray,
        tools: JSONArray
    ): AgentModelResult
}

/** Minimal Gemini REST client (no extra dependencies). Never throws: errors come back as Failure. */
class GeminiClient(
    private val apiKeyProvider: () -> String = { GeminiConfig.apiKey },
    private val isConfigured: () -> Boolean = { GeminiConfig.isConfigured }
) : AiModelClient {

    suspend fun generate(systemPrompt: String, turns: List<ChatTurn>): AiResult {
        if (turns.isEmpty()) return AiResult.Failure(AiError.UNKNOWN)
        return postContent(
            requestBody = buildRequestBody(systemPrompt, turns),
            onSuccess = { parseSuccess(it) },
            onFailure = { AiResult.Failure(it) }
        )
    }

    override suspend fun generateWithTools(
        systemPrompt: String,
        contents: JSONArray,
        tools: JSONArray
    ): AgentModelResult {
        if (contents.length() == 0) return AgentModelResult.Failure(AiError.UNKNOWN)
        return postContent(
            requestBody = buildToolRequestBody(systemPrompt, contents, tools),
            onSuccess = { parseToolResponse(it) },
            onFailure = { AgentModelResult.Failure(it) }
        )
    }

    private suspend fun <T> postContent(
        requestBody: String,
        onSuccess: (String) -> T,
        onFailure: (AiError) -> T
    ): T = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext onFailure(AiError.MISSING_KEY)

        var connection: HttpURLConnection? = null
        try {
            val url = URL("${GeminiConfig.BASE_URL}/${GeminiConfig.MODEL}:generateContent")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                // Key goes in a header (not the URL) so it never ends up in logs.
                setRequestProperty("x-goog-api-key", apiKeyProvider())
            }

            connection.outputStream.use {
                it.write(requestBody.toByteArray(Charsets.UTF_8))
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code in 200..299) onSuccess(body) else onFailure(mapHttpError(code, body))
        } catch (e: UnknownHostException) {
            onFailure(AiError.NO_INTERNET)
        } catch (e: ConnectException) {
            onFailure(AiError.NO_INTERNET)
        } catch (e: NoRouteToHostException) {
            onFailure(AiError.NO_INTERNET)
        } catch (e: SocketTimeoutException) {
            onFailure(AiError.TIMEOUT)
        } catch (e: JSONException) {
            onFailure(AiError.EMPTY_RESPONSE)
        } catch (e: IOException) {
            onFailure(AiError.NO_INTERNET)
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000

        /** Converts plain text chat turns into Gemini `contents` JSONArray. */
        internal fun turnsToContents(turns: List<ChatTurn>): JSONArray {
            val contents = JSONArray()
            turns.forEach { turn ->
                contents.put(
                    JSONObject()
                        .put("role", if (turn.fromUser) "user" else "model")
                        .put("parts", textPart(turn.text))
                )
            }
            return contents
        }

        internal fun buildRequestBody(systemPrompt: String, turns: List<ChatTurn>): String =
            buildBaseBody(systemPrompt, turnsToContents(turns)).toString()

        internal fun buildToolRequestBody(
            systemPrompt: String,
            contents: JSONArray,
            tools: JSONArray
        ): String {
            val body = buildBaseBody(systemPrompt, contents)
            if (tools.length() > 0) body.put("tools", tools)
            return body.toString()
        }

        /** Builds a `user`-role content carrying one `functionResponse` part per executed call. */
        internal fun buildFunctionResponseContent(
            responses: List<Pair<FunctionCall, ToolResult>>
        ): JSONObject {
            val parts = JSONArray()
            responses.forEach { (call, result) ->
                val responseObject = try {
                    JSONObject(result.json)
                } catch (e: JSONException) {
                    JSONObject().put("result", result.json)
                }
                val functionResponse = JSONObject()
                    .put("name", call.name)
                    .put("response", responseObject)
                if (!call.id.isNullOrEmpty()) {
                    functionResponse.put("id", call.id)
                }
                parts.put(JSONObject().put("functionResponse", functionResponse))
            }
            return JSONObject()
                .put("role", "user")
                .put("parts", parts)
        }

        internal fun parseSuccess(body: String): AiResult {
            val json = JSONObject(body)

            val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (blockReason.isNotEmpty()) return AiResult.Failure(AiError.SAFETY_BLOCKED)

            val candidates = json.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                return AiResult.Failure(AiError.EMPTY_RESPONSE)
            }
            val candidate = candidates.getJSONObject(0)

            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            val text = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue // skip reasoning summaries
                    text.append(part.optString("text"))
                }
            }

            val answer = text.toString().trim()
            if (answer.isNotEmpty()) return AiResult.Success(answer)

            return when (candidate.optString("finishReason")) {
                "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION" ->
                    AiResult.Failure(AiError.SAFETY_BLOCKED)
                else -> AiResult.Failure(AiError.EMPTY_RESPONSE)
            }
        }

        /**
         * Parses a Gemini response that may contain text, `functionCall` parts, or both.
         * Preserves the model's `content` JSON verbatim (including thought signatures).
         */
        internal fun parseToolResponse(body: String): AgentModelResult {
            val json = JSONObject(body)

            val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (blockReason.isNotEmpty()) return AgentModelResult.Failure(AiError.SAFETY_BLOCKED)

            val candidates = json.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                return AgentModelResult.Failure(AiError.EMPTY_RESPONSE)
            }
            val candidate = candidates.getJSONObject(0)
            val finishReason = candidate.optString("finishReason")

            val originalContent = candidate.optJSONObject("content")
                ?: return mapEmptyCandidate(finishReason)

            // Deep copy so callers cannot accidentally mutate shared state; ensure role is "model".
            val rawContent = JSONObject(originalContent.toString())
            if (rawContent.optString("role").isBlank()) rawContent.put("role", "model")

            val parts = originalContent.optJSONArray("parts")
            val text = StringBuilder()
            val functionCalls = mutableListOf<FunctionCall>()

            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue // skip reasoning summaries

                    val callJson = part.optJSONObject("functionCall")
                    if (callJson != null) {
                        val name = callJson.optString("name").trim()
                        if (name.isNotEmpty()) {
                            val argsCopy = callJson.optJSONObject("args")
                                ?.let { JSONObject(it.toString()) }
                                ?: JSONObject()
                            val id = callJson.optString("id").takeIf { it.isNotEmpty() }
                            functionCalls += FunctionCall(name = name, args = argsCopy, id = id)
                        }
                        continue
                    }

                    if (part.has("text") && !part.isNull("text")) {
                        text.append(part.optString("text"))
                    }
                }
            }

            val answer = text.toString().trim()
            if (functionCalls.isNotEmpty() || answer.isNotEmpty()) {
                return AgentModelResult.Success(
                    rawContent = rawContent,
                    text = answer,
                    functionCalls = functionCalls,
                    finishReason = finishReason
                )
            }

            return mapEmptyCandidate(finishReason)
        }

        internal fun mapHttpError(code: Int, body: String): AiError {
            val message = try {
                JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
            } catch (e: JSONException) {
                ""
            }
            return when {
                code == 400 && message.contains("API key", ignoreCase = true) -> AiError.INVALID_KEY
                code == 401 || code == 403 -> AiError.INVALID_KEY
                code == 404 -> AiError.MODEL_UNAVAILABLE
                code == 429 -> AiError.RATE_LIMIT
                code in 500..599 -> AiError.SERVER
                else -> AiError.UNKNOWN
            }
        }

        private fun textPart(text: String) = JSONArray().put(JSONObject().put("text", text))

        private fun buildBaseBody(systemPrompt: String, contents: JSONArray): JSONObject =
            JSONObject()
                .put("system_instruction", JSONObject().put("parts", textPart(systemPrompt)))
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", GeminiConfig.TEMPERATURE)
                        .put("maxOutputTokens", GeminiConfig.MAX_OUTPUT_TOKENS)
                )

        private fun mapEmptyCandidate(finishReason: String): AgentModelResult.Failure =
            when (finishReason) {
                "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION" ->
                    AgentModelResult.Failure(AiError.SAFETY_BLOCKED)
                else -> AgentModelResult.Failure(AiError.EMPTY_RESPONSE)
            }
    }
}
