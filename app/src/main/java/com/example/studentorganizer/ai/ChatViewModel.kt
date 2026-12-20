package com.example.studentorganizer.ai

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Holds the whole chat: messages, loading state and errors.
 * Survives screen rotation (history is kept in memory for the session).
 */
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val client = GeminiClient()

    private val _messages = MutableLiveData<List<ChatMessage>>(emptyList())
    val messages: LiveData<List<ChatMessage>> = _messages

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private var nextId = 0L
    private var job: Job? = null

    private val current: List<ChatMessage> get() = _messages.value.orEmpty()

    /** Sends a new question from the student. Ignored while a reply is still loading. */
    fun send(text: String) {
        val question = text.trim()
        if (question.isEmpty() || _isLoading.value == true) return
        _messages.value = current + ChatMessage(nextId++, Role.USER, question)
        requestReply()
    }

    /** Re-asks the last question after an error. */
    fun retry() {
        if (_isLoading.value == true) return
        if (current.lastOrNull { it.error == null }?.role != Role.USER) return
        requestReply()
    }

    fun clearChat() {
        job?.cancel()
        _isLoading.value = false
        _messages.value = emptyList()
    }

    private fun requestReply() {
        // Old error bubbles are transient: drop them before every new request.
        _messages.value = current.filter { it.error == null } +
                ChatMessage(nextId++, Role.LOADING)
        _isLoading.value = true

        job = viewModelScope.launch {
            val result = try {
                val snapshot = StudyContextBuilder.build(getApplication<Application>())
                client.generate(StudentAssistantPrompt.withContext(snapshot), buildTurns())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AiResult.Failure(AiError.UNKNOWN)
            }

            val withoutLoading = current.filter { it.role != Role.LOADING }
            _messages.value = withoutLoading + when (result) {
                is AiResult.Success -> ChatMessage(nextId++, Role.ASSISTANT, result.text)
                is AiResult.Failure -> ChatMessage(nextId++, Role.ASSISTANT, error = result.error)
            }
            _isLoading.value = false
        }
    }

    /** Conversation history sent to the model: recent, alternating, starting with a user turn. */
    private fun buildTurns(): List<ChatTurn> {
        val turns = mutableListOf<ChatTurn>()
        current
            .filter { it.error == null && (it.role == Role.USER || it.role == Role.ASSISTANT) }
            .takeLast(MAX_HISTORY_MESSAGES)
            .forEach { msg ->
                val fromUser = msg.role == Role.USER
                val last = turns.lastOrNull()
                if (last != null && last.fromUser == fromUser) {
                    turns[turns.lastIndex] = last.copy(text = last.text + "\n\n" + msg.text)
                } else {
                    turns += ChatTurn(fromUser, msg.text)
                }
            }
        while (turns.isNotEmpty() && !turns.first().fromUser) turns.removeAt(0)
        return turns
    }

    private companion object {
        const val MAX_HISTORY_MESSAGES = 20
    }
}
