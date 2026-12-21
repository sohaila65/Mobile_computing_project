package com.example.studentorganizer.ai

import com.example.studentorganizer.data.Course
import com.example.studentorganizer.data.CourseDao
import com.example.studentorganizer.data.SaveResult
import com.example.studentorganizer.data.Task
import com.example.studentorganizer.data.TaskDao
import com.example.studentorganizer.data.TaskRepository
import com.example.studentorganizer.data.TaskRules
import com.example.studentorganizer.data.TimetableDao
import com.example.studentorganizer.data.TimetableEntry
import com.example.studentorganizer.data.TimetableRepository
import com.example.studentorganizer.data.TimetableRules
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

/** Risk level decides whether a tool runs immediately, offers undo, or requires confirmation. */
enum class ToolRisk { READ_ONLY, REVERSIBLE, HIGH }

/** Cheap reversible action returned after mutating tools so the chat UI can offer Undo. */
sealed class UndoAction {
    data class DeleteTask(val task: Task) : UndoAction()
    data class RestoreTaskCompleted(val task: Task, val previousCompleted: Boolean) : UndoAction()
    data class DeleteTimetableEntry(val entry: TimetableEntry) : UndoAction()
}

/** Result of one tool execution. Errors are returned as JSON so the model can recover. */
data class ToolResult(
    val json: String,
    val summary: String,
    val isError: Boolean = false,
    val undoAction: UndoAction? = null
)

/** Outcome of pre-checking a HIGH-risk tool before asking the user to confirm. */
sealed class ConfirmationCheck {
    data object NotNeeded : ConfirmationCheck()
    data class Required(val summary: String) : ConfirmationCheck()
    data class CannotExecute(val errorResult: ToolResult) : ConfirmationCheck()
}

/** Outcome of matching a free-text course query against the student's courses. */
sealed class CourseResolution {
    data class Found(val course: Course) : CourseResolution()
    data class NotFound(val available: List<Course>) : CourseResolution()
    data class Ambiguous(val matches: List<Course>, val available: List<Course>) : CourseResolution()
}

/**
 * Executes agent tool calls against the app's existing Room repositories and DAOs.
 *
 * Dependencies are constructor-injected so tests can mock them with Mockito.
 * All writes go through the repositories so existing validation and conflict checks are reused.
 */
class AgentTools(
    private val taskRepository: TaskRepository,
    private val taskDao: TaskDao,
    private val courseDao: CourseDao,
    private val timetableRepository: TimetableRepository,
    private val timetableDao: TimetableDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val timeZone: TimeZone = TimeZone.getDefault()
) {

    /** Executes [name] with validated [args]. Never throws for invalid model arguments. */
    suspend fun execute(name: String, args: JSONObject): ToolResult = try {
        when (name) {
            ToolDeclarations.GET_TASKS -> getTasks(args)
            ToolDeclarations.GET_COURSES -> getCourses()
            ToolDeclarations.GET_TIMETABLE -> getTimetable(args)
            ToolDeclarations.ADD_TASK -> addTask(args)
            ToolDeclarations.COMPLETE_TASK -> completeTask(args)
            ToolDeclarations.DELETE_TASK -> deleteTask(args)
            ToolDeclarations.ADD_TIMETABLE_ENTRY -> addTimetableEntry(args)
            else -> errorResult("Unknown tool: $name", "Unknown tool")
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        errorResult("Tool failed: ${e.message ?: "unexpected error"}", "Action failed")
    }

    /**
     * Checks whether [name] requires confirmation and builds a human-readable summary.
     * For invalid arguments or missing rows, returns [ConfirmationCheck.CannotExecute]
     * so we don't ask the user to confirm an impossible action.
     */
    suspend fun prepareConfirmation(name: String, args: JSONObject): ConfirmationCheck {
        if (riskOf(name) != ToolRisk.HIGH) return ConfirmationCheck.NotNeeded
        if (name == ToolDeclarations.DELETE_TASK) {
            val taskId = args.strictInt("taskId")
                ?: return ConfirmationCheck.CannotExecute(
                    errorResult("taskId must be a valid integer.", "Invalid task ID")
                )
            val task = taskDao.getAllTasks().first().firstOrNull { it.taskId == taskId }
                ?: return ConfirmationCheck.CannotExecute(
                    errorResult("Task with taskId $taskId was not found.", "Task not found")
                )
            val courseName = task.courseId?.let { id ->
                courseDao.getAllCourses().first().firstOrNull { it.courseId == id }?.courseName
            }
            val courseSuffix = courseName?.let { " ($it)" }.orEmpty()
            val due = DateTimeParser.formatIsoDateTime(task.endMillis, timeZone)
            return ConfirmationCheck.Required(
                "Delete task \"${task.title}\"$courseSuffix due $due?"
            )
        }
        return ConfirmationCheck.Required("Run $name?")
    }

    /** Reverts a previous reversible tool action. Returns false if nothing could be undone. */
    suspend fun undo(action: UndoAction): Boolean = when (action) {
        is UndoAction.DeleteTask -> {
            taskRepository.delete(action.task)
            true
        }
        is UndoAction.RestoreTaskCompleted -> {
            taskRepository.setCompleted(action.task, action.previousCompleted)
            true
        }
        is UndoAction.DeleteTimetableEntry -> {
            timetableRepository.delete(action.entry)
            true
        }
    }

    private suspend fun getTasks(args: JSONObject): ToolResult {
        val filter = args.strictNonBlankString("filter")?.lowercase()
            ?: return errorResult(
                "Missing required 'filter' argument. Use one of: open, completed, overdue, all.",
                "Invalid task filter"
            )
        if (filter !in VALID_TASK_FILTERS) {
            return errorResult(
                "Invalid filter '$filter'. Valid values are: open, completed, overdue, all.",
                "Invalid task filter"
            )
        }

        val courses = courseDao.getAllCourses().first()
        val coursesById = courses.associateBy { it.courseId }

        val courseFilterId: Int? = if (args.hasNonNull("course")) {
            val query = args.strictNonBlankString("course")
                ?: return errorResult("'course' must be a non-empty string.", "Invalid course")
            when (val res = resolveCourse(query, courses)) {
                is CourseResolution.Found -> res.course.courseId
                is CourseResolution.NotFound ->
                    return errorResult(courseNotFoundMessage(query, res.available), "Course not found")
                is CourseResolution.Ambiguous ->
                    return errorResult(courseAmbiguousMessage(query, res.matches), "Ambiguous course")
            }
        } else null

        val now = clock()
        // Same visibility rule as Home & StudyContextBuilder: hide tasks whose course was deleted.
        val visibleTasks = taskDao.getAllTasks().first()
            .filter { it.courseId == null || it.courseId in coursesById }
            .filter { courseFilterId == null || it.courseId == courseFilterId }

        val filtered = when (filter) {
            "open" -> visibleTasks.filter { !it.isCompleted }.sortedBy { it.endMillis }
            "completed" -> visibleTasks.filter { it.isCompleted }.sortedByDescending { it.endMillis }
            "overdue" -> visibleTasks.filter { !it.isCompleted && it.endMillis < now }.sortedBy { it.endMillis }
            else -> visibleTasks.sortedWith(compareBy<Task> { it.isCompleted }.thenBy { it.endMillis })
        }

        val arr = JSONArray()
        filtered.forEach { task ->
            val status = when {
                task.isCompleted -> "completed"
                task.endMillis < now -> "overdue"
                else -> "open"
            }
            arr.put(
                JSONObject()
                    .put("taskId", task.taskId)
                    .put("title", task.title)
                    .put("course", task.courseId?.let { coursesById[it]?.courseName } ?: JSONObject.NULL)
                    .put("start", DateTimeParser.formatIsoDateTime(task.startMillis, timeZone))
                    .put("end", DateTimeParser.formatIsoDateTime(task.endMillis, timeZone))
                    .put("status", status)
                    .put("description", task.description)
            )
        }

        val payload = JSONObject()
            .put("filter", filter)
            .put("count", filtered.size)
            .put("tasks", arr)
            .toString()

        return ToolResult(payload, "Found ${filtered.size} task(s)")
    }

    private suspend fun getCourses(): ToolResult {
        val courses = courseDao.getAllCourses().first()
        val arr = JSONArray()
        courses.forEach { c ->
            arr.put(
                JSONObject()
                    .put("courseId", c.courseId)
                    .put("name", c.courseName)
                    .put("code", c.courseCode)
                    .put("instructor", c.instructorName)
                    .put("creditHours", c.creditHours)
            )
        }
        val payload = JSONObject()
            .put("count", courses.size)
            .put("courses", arr)
            .toString()

        return ToolResult(payload, "Found ${courses.size} course(s)")
    }

    private suspend fun getTimetable(args: JSONObject): ToolResult {
        val dayFilter: Int? = if (args.hasNonNull("day")) {
            val rawDay = args.strictNonBlankString("day")
                ?: return errorResult("'day' must be a weekday name like Sunday or Monday.", "Invalid day")
            DateTimeParser.parseDayOfWeek(rawDay)
                ?: return errorResult(
                    "Invalid day '$rawDay'. Use Sunday, Monday, Tuesday, Wednesday, Thursday, Friday, or Saturday.",
                    "Invalid day"
                )
        } else null

        val coursesById = courseDao.getAllCourses().first().associateBy { it.courseId }
        val entries = if (dayFilter != null) {
            timetableDao.getEntriesForDayOnce(dayFilter)
        } else {
            timetableDao.getAllEntries().first()
        }

        val visible = entries
            .mapNotNull { entry -> coursesById[entry.courseId]?.let { entry to it } }
            .sortedWith(compareBy({ it.first.dayOfWeek }, { it.first.startMinutes }))

        val arr = JSONArray()
        visible.forEach { (entry, course) ->
            arr.put(
                JSONObject()
                    .put("entryId", entry.entryId)
                    .put("course", course.courseName)
                    .put("courseCode", course.courseCode)
                    .put("day", DateTimeParser.dayName(entry.dayOfWeek))
                    .put("startTime", DateTimeParser.formatClockMinutes(entry.startMinutes))
                    .put("endTime", DateTimeParser.formatClockMinutes(entry.endMinutes))
                    .put("location", entry.location)
            )
        }

        val payload = JSONObject()
            .put("count", visible.size)
            .put("sessions", arr)
            .toString()

        val label = dayFilter?.let { " on ${DateTimeParser.dayName(it)}" }.orEmpty()
        return ToolResult(payload, "Found ${visible.size} class(es)$label")
    }

    private suspend fun addTask(args: JSONObject): ToolResult {
        val title = args.strictNonBlankString("title")
            ?: return errorResult("Task title is required and cannot be blank.", "Invalid task title")

        val endRaw = args.strictNonBlankString("end")
            ?: return errorResult(
                "Missing required 'end' date-time. Ask the student for a deadline in yyyy-MM-dd'T'HH:mm format.",
                "Missing deadline"
            )
        val endMillis = DateTimeParser.parseIsoDateTime(endRaw, timeZone)
            ?: return errorResult(
                "Invalid 'end' date-time '$endRaw'. Use ISO-8601 format yyyy-MM-dd'T'HH:mm.",
                "Invalid deadline"
            )

        val startMillis = if (args.hasNonNull("start")) {
            val startRaw = args.strictNonBlankString("start")
                ?: return errorResult("'start' must be a string in yyyy-MM-dd'T'HH:mm format.", "Invalid start time")
            DateTimeParser.parseIsoDateTime(startRaw, timeZone)
                ?: return errorResult(
                    "Invalid 'start' date-time '$startRaw'. Use ISO-8601 format yyyy-MM-dd'T'HH:mm.",
                    "Invalid start time"
                )
        } else {
            TaskRules.nextFullHour(clock())
        }

        val description = if (args.hasNonNull("description")) {
            args.strictString("description")
                ?: return errorResult("'description' must be a string.", "Invalid description")
        } else ""

        val resolvedCourse: Course? = if (args.hasNonNull("course")) {
            val query = args.strictNonBlankString("course")
                ?: return errorResult("'course' must be a non-empty string.", "Invalid course")
            val courses = courseDao.getAllCourses().first()
            when (val res = resolveCourse(query, courses)) {
                is CourseResolution.Found -> res.course
                is CourseResolution.NotFound ->
                    return errorResult(courseNotFoundMessage(query, res.available), "Course not found")
                is CourseResolution.Ambiguous ->
                    return errorResult(courseAmbiguousMessage(query, res.matches), "Ambiguous course")
            }
        } else null

        val task = Task(
            title = title,
            description = description,
            courseId = resolvedCourse?.courseId,
            startMillis = startMillis,
            endMillis = endMillis,
            isCompleted = false
        )

        if (task.endMillis <= task.startMillis) {
            return errorResult(
                "The end date-time (${DateTimeParser.formatIsoDateTime(endMillis, timeZone)}) must be after the start date-time (${DateTimeParser.formatIsoDateTime(startMillis, timeZone)}).",
                "End must be after start"
            )
        }

        val existingIds = taskDao.getAllTasks().first().map { it.taskId }.toSet()
        val saved = taskRepository.save(task)
        if (!saved) {
            return errorResult("Task validation failed. Check title and start/end dates.", "Invalid task")
        }

        // TaskDao.insertTask returns Unit, so look up the newly inserted row for its ID and Undo.
        val created = taskDao.getAllTasks().first()
            .filter { it.taskId !in existingIds && it.title == title && it.endMillis == endMillis }
            .maxByOrNull { it.taskId }

        val payload = JSONObject()
            .put("status", "created")
            .put("taskId", created?.taskId ?: JSONObject.NULL)
            .put("title", title)
            .put("course", resolvedCourse?.courseName ?: JSONObject.NULL)
            .put("start", DateTimeParser.formatIsoDateTime(startMillis, timeZone))
            .put("end", DateTimeParser.formatIsoDateTime(endMillis, timeZone))
            .toString()

        return ToolResult(
            json = payload,
            summary = "Task added: $title",
            undoAction = created?.let { UndoAction.DeleteTask(it) }
        )
    }

    private suspend fun completeTask(args: JSONObject): ToolResult {
        val taskId = args.strictInt("taskId")
            ?: return errorResult("taskId must be a valid integer.", "Invalid task ID")

        val completed = if (args.hasNonNull("completed")) {
            args.strictBoolean("completed")
                ?: return errorResult("'completed' must be a boolean (true or false).", "Invalid completed value")
        } else true

        val task = taskDao.getAllTasks().first().firstOrNull { it.taskId == taskId }
            ?: return errorResult("Task with taskId $taskId was not found.", "Task not found")

        taskRepository.setCompleted(task, completed)

        val payload = JSONObject()
            .put("status", if (completed) "completed" else "reopened")
            .put("taskId", task.taskId)
            .put("title", task.title)
            .put("completed", completed)
            .toString()

        val summary = if (completed) "Marked done: ${task.title}" else "Reopened: ${task.title}"
        val undo = if (task.isCompleted != completed) {
            UndoAction.RestoreTaskCompleted(task.copy(isCompleted = completed), task.isCompleted)
        } else null

        return ToolResult(json = payload, summary = summary, undoAction = undo)
    }

    private suspend fun deleteTask(args: JSONObject): ToolResult {
        val taskId = args.strictInt("taskId")
            ?: return errorResult("taskId must be a valid integer.", "Invalid task ID")

        val task = taskDao.getAllTasks().first().firstOrNull { it.taskId == taskId }
            ?: return errorResult("Task with taskId $taskId was not found.", "Task not found")

        taskRepository.delete(task)

        val payload = JSONObject()
            .put("status", "deleted")
            .put("taskId", task.taskId)
            .put("title", task.title)
            .toString()

        return ToolResult(json = payload, summary = "Deleted task: ${task.title}")
    }

    private suspend fun addTimetableEntry(args: JSONObject): ToolResult {
        val courseQuery = args.strictNonBlankString("course")
            ?: return errorResult("'course' is required and cannot be blank.", "Invalid course")
        val dayRaw = args.strictNonBlankString("day")
            ?: return errorResult("'day' is required (Sunday..Saturday).", "Invalid day")
        val day = DateTimeParser.parseDayOfWeek(dayRaw)
            ?: return errorResult(
                "Invalid day '$dayRaw'. Use Sunday, Monday, Tuesday, Wednesday, Thursday, Friday, or Saturday.",
                "Invalid day"
            )
        val startRaw = args.strictNonBlankString("startTime")
            ?: return errorResult("'startTime' is required in 24-hour HH:mm format.", "Invalid start time")
        val startMinutes = DateTimeParser.parseClockMinutes(startRaw, allowEndOfDay = false)
            ?: return errorResult("Invalid 'startTime' '$startRaw'. Use 24-hour HH:mm format.", "Invalid start time")
        val endRaw = args.strictNonBlankString("endTime")
            ?: return errorResult("'endTime' is required in 24-hour HH:mm format.", "Invalid end time")
        val endMinutes = DateTimeParser.parseClockMinutes(endRaw, allowEndOfDay = true)
            ?: return errorResult("Invalid 'endTime' '$endRaw'. Use 24-hour HH:mm format.", "Invalid end time")
        val location = if (args.hasNonNull("location")) {
            args.strictString("location")?.trim()
                ?: return errorResult("'location' must be a string.", "Invalid location")
        } else ""

        val courses = courseDao.getAllCourses().first()
        val course = when (val res = resolveCourse(courseQuery, courses)) {
            is CourseResolution.Found -> res.course
            is CourseResolution.NotFound ->
                return errorResult(courseNotFoundMessage(courseQuery, res.available), "Course not found")
            is CourseResolution.Ambiguous ->
                return errorResult(courseAmbiguousMessage(courseQuery, res.matches), "Ambiguous course")
        }

        val entry = TimetableEntry(
            courseId = course.courseId,
            dayOfWeek = day,
            startMinutes = startMinutes,
            endMinutes = endMinutes,
            location = location
        )

        val existingIds = timetableDao.getEntriesForDayOnce(day).map { it.entryId }.toSet()
        return when (val result = timetableRepository.save(entry)) {
            is SaveResult.Invalid -> {
                val msg = when (result.problem) {
                    TimetableRules.Problem.INVALID_DAY -> "Day of week must be Sunday through Saturday."
                    TimetableRules.Problem.INVALID_TIME -> "Time must be a valid 24-hour time."
                    TimetableRules.Problem.END_NOT_AFTER_START -> "endTime must be after startTime."
                }
                errorResult(msg, "Invalid class time")
            }
            is SaveResult.Conflict -> {
                val otherCourse = courses.firstOrNull { it.courseId == result.other.courseId }?.courseName
                    ?: "another class"
                val range = "${DateTimeParser.formatClockMinutes(result.other.startMinutes)}-" +
                    DateTimeParser.formatClockMinutes(result.other.endMinutes)
                errorResult(
                    "Timetable conflict on ${DateTimeParser.dayName(day)}: overlaps with $otherCourse ($range).",
                    "Timetable conflict"
                )
            }
            SaveResult.Saved -> {
                val created = timetableDao.getEntriesForDayOnce(day)
                    .filter {
                        it.entryId !in existingIds &&
                            it.courseId == course.courseId &&
                            it.startMinutes == startMinutes &&
                            it.endMinutes == endMinutes
                    }
                    .maxByOrNull { it.entryId }

                val timeRange = "${DateTimeParser.formatClockMinutes(startMinutes)}-${DateTimeParser.formatClockMinutes(endMinutes)}"
                val payload = JSONObject()
                    .put("status", "created")
                    .put("entryId", created?.entryId ?: JSONObject.NULL)
                    .put("course", course.courseName)
                    .put("day", DateTimeParser.dayName(day))
                    .put("startTime", DateTimeParser.formatClockMinutes(startMinutes))
                    .put("endTime", DateTimeParser.formatClockMinutes(endMinutes))
                    .put("location", location)
                    .toString()

                ToolResult(
                    json = payload,
                    summary = "Class added: ${course.courseName} (${DateTimeParser.dayName(day)} $timeRange)",
                    undoAction = created?.let { UndoAction.DeleteTimetableEntry(it) }
                )
            }
        }
    }

    companion object {
        private val VALID_TASK_FILTERS = setOf("open", "completed", "overdue", "all")

        /** Risk classification for every known tool. Unknown tools default to READ_ONLY so they return an error cleanly. */
        fun riskOf(toolName: String): ToolRisk = when (toolName) {
            ToolDeclarations.GET_TASKS,
            ToolDeclarations.GET_COURSES,
            ToolDeclarations.GET_TIMETABLE -> ToolRisk.READ_ONLY
            ToolDeclarations.ADD_TASK,
            ToolDeclarations.COMPLETE_TASK,
            ToolDeclarations.ADD_TIMETABLE_ENTRY -> ToolRisk.REVERSIBLE
            ToolDeclarations.DELETE_TASK -> ToolRisk.HIGH
            else -> ToolRisk.READ_ONLY
        }

        /**
         * Matches a user/model-supplied course query (case-insensitive, trimmed).
         * Tries exact match on name or code first, then substring match.
         */
        fun resolveCourse(query: String, courses: List<Course>): CourseResolution {
            val needle = query.trim().lowercase()
            if (needle.isEmpty()) return CourseResolution.NotFound(courses)

            val exact = courses.filter {
                it.courseName.trim().lowercase() == needle ||
                    it.courseCode.trim().lowercase() == needle
            }
            if (exact.size == 1) return CourseResolution.Found(exact.first())
            if (exact.size > 1) return CourseResolution.Ambiguous(exact, courses)

            val partial = courses.filter {
                it.courseName.trim().lowercase().contains(needle) ||
                    it.courseCode.trim().lowercase().contains(needle)
            }
            return when {
                partial.size == 1 -> CourseResolution.Found(partial.first())
                partial.size > 1 -> CourseResolution.Ambiguous(partial, courses)
                else -> CourseResolution.NotFound(courses)
            }
        }

        internal fun errorResult(message: String, summary: String): ToolResult = ToolResult(
            json = JSONObject().put("error", message).toString(),
            summary = summary,
            isError = true
        )

        private fun courseNotFoundMessage(query: String, available: List<Course>): String {
            if (available.isEmpty()) {
                return "Course '$query' was not found because there are no courses yet."
            }
            val list = available.joinToString(", ") { "${it.courseName} (${it.courseCode})" }
            return "Course '$query' was not found. Valid courses: $list."
        }

        private fun courseAmbiguousMessage(query: String, matches: List<Course>): String {
            val list = matches.joinToString(", ") { "${it.courseName} (${it.courseCode})" }
            return "Course '$query' matches multiple courses: $list. Please specify the exact name or code."
        }

        private fun JSONObject.hasNonNull(key: String): Boolean = has(key) && !isNull(key)

        private fun JSONObject.strictString(key: String): String? =
            if (!hasNonNull(key)) null else opt(key) as? String

        private fun JSONObject.strictNonBlankString(key: String): String? =
            strictString(key)?.trim()?.takeIf { it.isNotEmpty() }

        private fun JSONObject.strictInt(key: String): Int? = when (val value = if (hasNonNull(key)) opt(key) else null) {
            is Int -> value
            is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
            else -> null
        }

        private fun JSONObject.strictBoolean(key: String): Boolean? =
            if (!hasNonNull(key)) null else opt(key) as? Boolean
    }
}
