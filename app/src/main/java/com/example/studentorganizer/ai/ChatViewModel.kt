package com.example.studentorganizer.ai

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.studentorganizer.R
import com.example.studentorganizer.data.AppDatabase
import com.example.studentorganizer.data.TaskDatabase
import com.example.studentorganizer.data.TaskRepository
import com.example.studentorganizer.data.TimetableDatabase
import com.example.studentorganizer.data.TimetableRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Pending confirmation prompt for a HIGH-risk agent tool (survives rotation). */
data class ConfirmationRequest(val id: Long, val summary: String)

/**
 * Holds the whole chat: messages, loading state, agent action log, and pending confirmations.
 * Survives screen rotation (history and action log are kept in memory for the session).
 */
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val client = GeminiClient()
    private val agentTools by lazy {
        val app = getApplication<Application>()
        val courseDao = AppDatabase.getInstance(app).courseDao()
        val taskDao = TaskDatabase.getInstance(app).taskDao()
        val timetableDao = TimetableDatabase.getInstance(app).timetableDao()
        AgentTools(
            taskRepository = TaskRepository(taskDao),
            taskDao = taskDao,
            courseDao = courseDao,
            timetableRepository = TimetableRepository(timetableDao),
            timetableDao = timetableDao
        )
    }
    private val agentRunner by lazy { AgentRunner(client = client, tools = agentTools) }

    private val _messages = MutableLiveData<List<ChatMessage>>(emptyList())
    val messages: LiveData<List<ChatMessage>> = _messages

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _actionLog = MutableLiveData<List<ActionLogEntry>>(emptyList())
    val actionLog: LiveData<List<ActionLogEntry>> = _actionLog

    private val _pendingConfirmation = MutableLiveData<ConfirmationRequest?>(null)
    val pendingConfirmation: LiveData<ConfirmationRequest?> = _pendingConfirmation

    private var nextId = 0L
    private var nextConfirmId = 0L
    private var job: Job? = null
    private var activeStatusId: Long? = null
    private var confirmationDeferred: CompletableDeferred<Boolean>? = null

    private val current: List<ChatMessage> get() = _messages.value.orEmpty()

    /** Sends a new question or action request from the student. Ignored while busy. */
    fun send(text: String) {
        val question = text.trim()
        if (question.isEmpty() || _isLoading.value == true) return
        _messages.value = current + ChatMessage(nextId++, Role.USER, question)
        requestReply()
    }

    /** Re-asks the last user message after an error. */
    fun retry() {
        if (_isLoading.value == true) return
        val lastChatRole = current
            .lastOrNull { it.error == null && (it.role == Role.USER || it.role == Role.ASSISTANT) }
            ?.role
        if (lastChatRole != Role.USER) return
        requestReply()
    }

    /** Cancels the currently running agent turn cleanly. */
    fun stop() {
        if (_isLoading.value != true) return
        job?.cancel()
        job = null
        activeStatusId = null
        clearConfirmation()
        val stoppedText = getApplication<Application>().getString(R.string.ai_status_stopped)
        _messages.value = current.filter { it.role != Role.LOADING } +
            ChatMessage(nextId++, Role.STATUS, text = stoppedText)
        _isLoading.value = false
    }

    fun clearChat() {
        job?.cancel()
        job = null
        activeStatusId = null
        clearConfirmation()
        _isLoading.value = false
        _actionLog.value = emptyList()
        _messages.value = emptyList()
    }

    /** Answers the active confirmation dialog without leaking or hanging on rotation. */
    fun resolveConfirmation(requestId: Long, approved: Boolean) {
        val active = _pendingConfirmation.value ?: return
        if (active.id != requestId) return
        confirmationDeferred?.complete(approved)
        confirmationDeferred = null
        _pendingConfirmation.value = null
    }

    /** Undoes a reversible agent action attached to a status row. */
    fun undo(messageId: Long) {
        val target = current.firstOrNull { it.id == messageId } ?: return
        val action = target.undoAction ?: return
        if (target.undoDone) return

        // Mark immediately to prevent double-taps while the DB write runs.
        updateMessage(messageId) { it.copy(undoDone = true) }

        viewModelScope.launch {
            try {
                agentTools.undo(action)
                val undoneLabel = getApplication<Application>().getString(R.string.ai_status_undone, target.text)
                updateMessage(messageId) { it.copy(text = undoneLabel, undoDone = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateMessage(messageId) { it.copy(undoDone = false) }
            }
        }
    }

    override fun onCleared() {
        job?.cancel()
        clearConfirmation()
        super.onCleared()
    }

    private fun requestReply() {
        // Old error bubbles are transient: drop them before every new request.
        _messages.value = current.filter { it.error == null } +
            ChatMessage(nextId++, Role.LOADING)
        _isLoading.value = true

        job = viewModelScope.launch {
            val outcome = try {
                val snapshot = StudyContextBuilder.build(getApplication<Application>())
                agentRunner.run(
                    systemPrompt = StudentAssistantPrompt.withContext(snapshot),
                    historyTurns = buildTurns(),
                    confirm = { summary -> awaitConfirmation(summary) },
                    onToolStarted = { toolName -> showToolStarted(toolName) },
                    onToolFinished = { entry, result -> recordToolFinished(entry, result) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AgentRunner.Outcome.Failed(AiError.UNKNOWN)
            } finally {
                activeStatusId = null
                clearConfirmation()
            }

            val withoutLoading = current.filter { it.role != Role.LOADING }
            _messages.value = withoutLoading + when (outcome) {
                is AgentRunner.Outcome.Answer -> ChatMessage(nextId++, Role.ASSISTANT, outcome.text)
                is AgentRunner.Outcome.Failed -> ChatMessage(nextId++, Role.ASSISTANT, error = outcome.error)
            }
            _isLoading.value = false
        }
    }

    private suspend fun awaitConfirmation(summary: String): Boolean {
        val requestId = nextConfirmId++
        val deferred = CompletableDeferred<Boolean>()
        confirmationDeferred = deferred
        _pendingConfirmation.value = ConfirmationRequest(requestId, summary)
        return try {
            deferred.await()
        } finally {
            if (confirmationDeferred === deferred) {
                confirmationDeferred = null
                _pendingConfirmation.value = null
            }
            if (!deferred.isCompleted) deferred.cancel()
        }
    }

    private fun clearConfirmation() {
        confirmationDeferred?.cancel()
        confirmationDeferred = null
        _pendingConfirmation.value = null
    }

    private fun showToolStarted(toolName: String) {
        val label = getApplication<Application>().getString(toolProgressRes(toolName))
        val statusId = nextId++
        activeStatusId = statusId
        val statusMsg = ChatMessage(statusId, Role.STATUS, text = label)

        // Keep the loading spinner at the very bottom.
        val list = current
        val loadingIndex = list.indexOfLast { it.role == Role.LOADING }
        _messages.value = if (loadingIndex >= 0) {
            list.toMutableList().apply { add(loadingIndex, statusMsg) }
        } else {
            list + statusMsg
        }
    }

    private fun recordToolFinished(entry: ActionLogEntry, result: ToolResult) {
        _actionLog.value = _actionLog.value.orEmpty() + entry
        val statusId = activeStatusId
        if (statusId != null) {
            updateMessage(statusId) {
                it.copy(
                    text = result.summary,
                    undoAction = if (result.isError) null else result.undoAction
                )
            }
        }
        activeStatusId = null
    }

    private fun updateMessage(id: Long, transform: (ChatMessage) -> ChatMessage) {
        _messages.value = current.map { if (it.id == id) transform(it) else it }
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

    @StringRes
    private fun toolProgressRes(toolName: String): Int = when (toolName) {
        ToolDeclarations.GET_TASKS -> R.string.ai_tool_get_tasks
        ToolDeclarations.GET_COURSES -> R.string.ai_tool_get_courses
        ToolDeclarations.GET_TIMETABLE -> R.string.ai_tool_get_timetable
        ToolDeclarations.ADD_TASK -> R.string.ai_tool_add_task
        ToolDeclarations.COMPLETE_TASK -> R.string.ai_tool_complete_task
        ToolDeclarations.DELETE_TASK -> R.string.ai_tool_delete_task
        ToolDeclarations.ADD_TIMETABLE_ENTRY -> R.string.ai_tool_add_timetable
        else -> R.string.ai_tool_generic
    }

    private companion object {
        const val MAX_HISTORY_MESSAGES = 20
    }
}
