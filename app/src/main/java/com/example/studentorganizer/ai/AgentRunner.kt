package com.example.studentorganizer.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

/**
 * Runs the multi-step tool-calling loop for one student request.
 *
 * Flow: send system prompt + conversation contents + tool schemas ->
 * if the model replies with `functionCall` parts, execute each tool (with confirmation
 * for HIGH-risk actions), append the model's content verbatim and the `functionResponse`
 * content, then ask the model again until it returns a final text answer.
 *
 * Guards:
 * - Stops after [maxSteps] iterations (default 8).
 * - Aborts if the model repeats the exact same tool call(s) twice in a row.
 * - Never throws (except [CancellationException] so Stop works cleanly).
 */
class AgentRunner(
    private val client: AiModelClient,
    private val tools: AgentTools,
    private val toolDeclarations: JSONArray = ToolDeclarations.buildTools(),
    private val maxSteps: Int = DEFAULT_MAX_STEPS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    sealed class Outcome {
        data class Answer(val text: String) : Outcome()
        data class Failed(val error: AiError) : Outcome()
    }

    suspend fun run(
        systemPrompt: String,
        historyTurns: List<ChatTurn>,
        confirm: suspend (summary: String) -> Boolean,
        onToolStarted: (toolName: String) -> Unit = {},
        onToolFinished: (entry: ActionLogEntry, result: ToolResult) -> Unit = { _, _ -> }
    ): Outcome = try {
        val contents = GeminiClient.turnsToContents(historyTurns)
        if (contents.length() == 0) {
            Outcome.Failed(AiError.UNKNOWN)
        } else {
            runLoop(systemPrompt, contents, confirm, onToolStarted, onToolFinished)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Failed(AiError.UNKNOWN)
    }

    private suspend fun runLoop(
        systemPrompt: String,
        contents: JSONArray,
        confirm: suspend (summary: String) -> Boolean,
        onToolStarted: (toolName: String) -> Unit,
        onToolFinished: (entry: ActionLogEntry, result: ToolResult) -> Unit
    ): Outcome {
        var previousSignature: String? = null

        for (step in 1..maxSteps) {
            currentCoroutineContext().ensureActive()

            when (val modelResult = client.generateWithTools(systemPrompt, contents, toolDeclarations)) {
                is AgentModelResult.Failure -> return Outcome.Failed(modelResult.error)
                is AgentModelResult.Success -> {
                    val calls = modelResult.functionCalls
                    if (calls.isEmpty()) {
                        return if (modelResult.text.isNotEmpty()) {
                            Outcome.Answer(modelResult.text)
                        } else {
                            Outcome.Failed(AiError.EMPTY_RESPONSE)
                        }
                    }

                    val signature = callSignature(calls)
                    if (signature == previousSignature) {
                        return Outcome.Failed(AiError.AGENT_REPEATED_CALL)
                    }
                    previousSignature = signature

                    // Keep the model's content exactly as returned (preserves thought signatures).
                    contents.put(modelResult.rawContent)

                    val responses = mutableListOf<Pair<FunctionCall, ToolResult>>()
                    for (call in calls) {
                        currentCoroutineContext().ensureActive()
                        onToolStarted(call.name)

                        val toolResult = executeWithSafety(call, confirm)
                        val logEntry = ActionLogEntry(
                            timestampMillis = clock(),
                            toolName = call.name,
                            argsSummary = summarizeArgs(call.args),
                            resultSummary = toolResult.summary,
                            isError = toolResult.isError
                        )
                        onToolFinished(logEntry, toolResult)
                        responses += call to toolResult
                    }

                    contents.put(GeminiClient.buildFunctionResponseContent(responses))
                }
            }
        }

        return Outcome.Failed(AiError.AGENT_MAX_STEPS)
    }

    private suspend fun executeWithSafety(
        call: FunctionCall,
        confirm: suspend (summary: String) -> Boolean
    ): ToolResult {
        if (AgentTools.riskOf(call.name) != ToolRisk.HIGH) {
            return tools.execute(call.name, call.args)
        }

        return when (val check = tools.prepareConfirmation(call.name, call.args)) {
            ConfirmationCheck.NotNeeded -> tools.execute(call.name, call.args)
            is ConfirmationCheck.CannotExecute -> check.errorResult
            is ConfirmationCheck.Required -> {
                val approved = confirm(check.summary)
                if (approved) {
                    tools.execute(call.name, call.args)
                } else {
                    AgentTools.errorResult("The user declined", "Action cancelled by user")
                }
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_STEPS = 8

        /** Order-independent signature so repeated identical calls are detected reliably. */
        internal fun callSignature(calls: List<FunctionCall>): String =
            calls.joinToString("|") { call -> "${call.name}:${canonicalJson(call.args)}" }

        internal fun summarizeArgs(args: JSONObject): String {
            val keys = args.keys().asSequence().toList().sorted()
            if (keys.isEmpty()) return "(no arguments)"
            return keys.joinToString(", ") { key -> "$key=${args.opt(key)}" }
        }

        private fun canonicalJson(value: Any?): String = when (value) {
            is JSONObject -> {
                val sortedKeys = value.keys().asSequence().toList().sorted()
                sortedKeys.joinToString(",", "{", "}") { k ->
                    "${JSONObject.quote(k)}:${canonicalJson(value.opt(k))}"
                }
            }
            is JSONArray -> {
                (0 until value.length()).joinToString(",", "[", "]") { i ->
                    canonicalJson(value.opt(i))
                }
            }
            is String -> JSONObject.quote(value)
            null, JSONObject.NULL -> "null"
            else -> value.toString()
        }
    }
}
