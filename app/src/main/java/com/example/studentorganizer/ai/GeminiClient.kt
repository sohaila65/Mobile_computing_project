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

/** Minimal Gemini REST client (no extra dependencies). Never throws: errors come back as [AiResult.Failure]. */
class GeminiClient(
    private val apiKeyProvider: () -> String = { GeminiConfig.apiKey },
    private val isConfigured: () -> Boolean = { GeminiConfig.isConfigured }
) {

    suspend fun generate(systemPrompt: String, turns: List<ChatTurn>): AiResult =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext AiResult.Failure(AiError.MISSING_KEY)
            if (turns.isEmpty()) return@withContext AiResult.Failure(AiError.UNKNOWN)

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
                    it.write(buildRequestBody(systemPrompt, turns).toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                if (code in 200..299) parseSuccess(body) else AiResult.Failure(mapHttpError(code, body))
            } catch (e: UnknownHostException) {
                AiResult.Failure(AiError.NO_INTERNET)
            } catch (e: ConnectException) {
                AiResult.Failure(AiError.NO_INTERNET)
            } catch (e: NoRouteToHostException) {
                AiResult.Failure(AiError.NO_INTERNET)
            } catch (e: SocketTimeoutException) {
                AiResult.Failure(AiError.TIMEOUT)
            } catch (e: JSONException) {
                AiResult.Failure(AiError.EMPTY_RESPONSE)
            } catch (e: IOException) {
                AiResult.Failure(AiError.NO_INTERNET)
            } finally {
                connection?.disconnect()
            }
        }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000

        internal fun buildRequestBody(systemPrompt: String, turns: List<ChatTurn>): String {
            fun textPart(text: String) = JSONArray().put(JSONObject().put("text", text))

            val contents = JSONArray()
            turns.forEach { turn ->
                contents.put(
                    JSONObject()
                        .put("role", if (turn.fromUser) "user" else "model")
                        .put("parts", textPart(turn.text))
                )
            }
            return JSONObject()
                .put("system_instruction", JSONObject().put("parts", textPart(systemPrompt)))
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", GeminiConfig.TEMPERATURE)
                        .put("maxOutputTokens", GeminiConfig.MAX_OUTPUT_TOKENS)
                )
                .toString()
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
    }
}
