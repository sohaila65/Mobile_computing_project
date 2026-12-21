package com.example.studentorganizer.ai

import androidx.annotation.StringRes
import com.example.studentorganizer.R
import org.json.JSONObject

enum class Role { USER, ASSISTANT, LOADING, STATUS }

/** Everything that can go wrong when talking to the AI, each with a user-facing message. */
enum class AiError(@StringRes val messageRes: Int, val canRetry: Boolean = true) {
    MISSING_KEY(R.string.ai_error_missing_key, canRetry = false),
    INVALID_KEY(R.string.ai_error_invalid_key, canRetry = false),
    NO_INTERNET(R.string.ai_error_no_internet),
    TIMEOUT(R.string.ai_error_timeout),
    RATE_LIMIT(R.string.ai_error_rate_limit),
    SAFETY_BLOCKED(R.string.ai_error_safety, canRetry = false),
    EMPTY_RESPONSE(R.string.ai_error_empty),
    MODEL_UNAVAILABLE(R.string.ai_error_model, canRetry = false),
    SERVER(R.string.ai_error_server),
    AGENT_MAX_STEPS(R.string.ai_error_max_steps, canRetry = false),
    AGENT_REPEATED_CALL(R.string.ai_error_repeated_call, canRetry = false),
    UNKNOWN(R.string.ai_error_unknown)
}

/** One row in the chat list. [error] is non-null for an assistant-side error bubble. */
data class ChatMessage(
    val id: Long,
    val role: Role,
    val text: String = "",
    val error: AiError? = null,
    val undoAction: UndoAction? = null,
    val undoDone: Boolean = false
)

/** A single turn sent to the model (history). */
data class ChatTurn(val fromUser: Boolean, val text: String)

sealed class AiResult {
    data class Success(val text: String) : AiResult()
    data class Failure(val error: AiError) : AiResult()
}

/** One function call emitted by Gemini inside a model response. */
data class FunctionCall(
    val name: String,
    val args: JSONObject,
    val id: String? = null
)

/**
 * Result of a single tool-enabled model call.
 * [rawContent] is kept untouched so thought signatures and extra part fields are echoed back verbatim.
 */
sealed class AgentModelResult {
    data class Success(
        val rawContent: JSONObject,
        val text: String,
        val functionCalls: List<FunctionCall>,
        val finishReason: String = ""
    ) : AgentModelResult()

    data class Failure(val error: AiError) : AgentModelResult()
}

/** Entry recorded in the in-memory action log for the current chat session. */
data class ActionLogEntry(
    val timestampMillis: Long,
    val toolName: String,
    val argsSummary: String,
    val resultSummary: String,
    val isError: Boolean
)
