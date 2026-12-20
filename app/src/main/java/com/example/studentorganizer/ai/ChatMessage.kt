package com.example.studentorganizer.ai

import androidx.annotation.StringRes
import com.example.studentorganizer.R

enum class Role { USER, ASSISTANT, LOADING }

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
    UNKNOWN(R.string.ai_error_unknown)
}

/** One row in the chat list. [error] is non-null for an assistant-side error bubble. */
data class ChatMessage(
    val id: Long,
    val role: Role,
    val text: String = "",
    val error: AiError? = null
)

/** A single turn sent to the model (history). */
data class ChatTurn(val fromUser: Boolean, val text: String)

sealed class AiResult {
    data class Success(val text: String) : AiResult()
    data class Failure(val error: AiError) : AiResult()
}
