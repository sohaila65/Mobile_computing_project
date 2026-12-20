package com.example.studentorganizer.ai

import android.content.Context
import com.example.studentorganizer.data.AppDatabase
import com.example.studentorganizer.data.Task
import com.example.studentorganizer.data.TaskDatabase
import com.example.studentorganizer.data.TimetableDatabase
import kotlinx.coroutines.flow.first
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Builds a plain-text snapshot of the student's data (courses, tasks, timetable, notes)
 * so the AI can understand questions about "my tasks", "my classes", "my notes"...
 * It is rebuilt for every request so the answers always reflect the current data.
 */
object StudyContextBuilder {

    private const val MAX_OPEN_TASKS = 40
    private const val MAX_DONE_TASKS = 10
    private const val MAX_NOTES = 15
    private const val NOTE_PREVIEW_CHARS = 300
    private const val TASK_DESC_CHARS = 120

    suspend fun build(context: Context, now: Long = System.currentTimeMillis()): String {
        val app = context.applicationContext
        val appDb = AppDatabase.getInstance(app)

        val courses = appDb.courseDao().getAllCourses().first()
        val notes = appDb.noteDao().getAllNotes().first()
        val allTasks = TaskDatabase.getInstance(app).taskDao().getAllTasks().first()
        val entries = TimetableDatabase.getInstance(app).timetableDao().getAllEntries().first()

        val coursesById = courses.associateBy { it.courseId }
        // Same rule as the Home screen: hide tasks whose course was deleted.
        val tasks = allTasks.filter { it.courseId == null || it.courseId in coursesById }

        val dateFmt = SimpleDateFormat("EEE d MMM yyyy, HH:mm", Locale.ENGLISH)
        fun stamp(millis: Long) = dateFmt.format(Date(millis))

        return buildString {
            appendLine("=== STUDENT DATA SNAPSHOT ===")
            appendLine("Current date and time: ${stamp(now)}")
            appendLine()

            appendLine("COURSES (${courses.size}):")
            if (courses.isEmpty()) appendLine("- (none)")
            courses.forEach {
                appendLine("- ${it.courseName} (${it.courseCode}), instructor: ${it.instructorName.ifBlank { "n/a" }}, ${it.creditHours} credit hours")
            }
            appendLine()

            val open = tasks.filter { !it.isCompleted }.sortedBy { it.endMillis }
            val done = tasks.filter { it.isCompleted }
            appendLine("OPEN TASKS (${open.size}${if (open.size > MAX_OPEN_TASKS) ", showing first $MAX_OPEN_TASKS by deadline" else ""}):")
            if (open.isEmpty()) appendLine("- (none)")
            open.take(MAX_OPEN_TASKS).forEach { task ->
                appendLine("- ${describeTask(task, coursesById[task.courseId]?.courseName, now) { stamp(it) }}")
            }
            appendLine()

            appendLine("COMPLETED TASKS (${done.size}${if (done.size > MAX_DONE_TASKS) ", showing last $MAX_DONE_TASKS" else ""}):")
            if (done.isEmpty()) appendLine("- (none)")
            done.sortedByDescending { it.endMillis }.take(MAX_DONE_TASKS).forEach {
                appendLine("- \"${it.title}\"${it.courseId?.let { id -> coursesById[id]?.let { c -> " (${c.courseName})" } }.orEmpty()}")
            }
            appendLine()

            appendLine("WEEKLY TIMETABLE (${entries.size} sessions):")
            val days = DateFormatSymbols.getInstance(Locale.ENGLISH).weekdays // index 1 = Sunday
            val sessions = entries.mapNotNull { e -> coursesById[e.courseId]?.let { e to it } }
            if (sessions.isEmpty()) appendLine("- (none)")
            sessions.forEach { (e, course) ->
                val place = e.location.trim().let { if (it.isEmpty()) "" else ", location: $it" }
                appendLine("- ${days.getOrElse(e.dayOfWeek) { "?" }} ${clock(e.startMinutes)}-${clock(e.endMinutes)}: ${course.courseName}$place")
            }
            appendLine()

            appendLine("NOTES (${notes.size}${if (notes.size > MAX_NOTES) ", showing latest $MAX_NOTES" else ""}):")
            if (notes.isEmpty()) appendLine("- (none)")
            notes.take(MAX_NOTES).forEach { note ->
                val course = coursesById[note.courseId]?.courseName ?: "unknown course"
                val tag = note.tag.trim().let { if (it.isEmpty()) "" else " [$it]" }
                val preview = note.content.trim().replace(Regex("\\s+"), " ").take(NOTE_PREVIEW_CHARS)
                appendLine("- \"${note.title}\"$tag ($course): $preview")
            }
            appendLine("=== END OF SNAPSHOT ===")
        }
    }

    private fun describeTask(task: Task, courseName: String?, now: Long, stamp: (Long) -> String): String {
        val status = when {
            task.endMillis < now -> " [OVERDUE]"
            task.startMillis <= now -> " [IN PROGRESS]"
            else -> ""
        }
        val course = courseName?.let { " | course: $it" }.orEmpty()
        val desc = task.description.trim().replace(Regex("\\s+"), " ").take(TASK_DESC_CHARS)
            .let { if (it.isEmpty()) "" else " | $it" }
        return "\"${task.title}\"$course | ${stamp(task.startMillis)} -> ${stamp(task.endMillis)}$status$desc"
    }

    private fun clock(minutes: Int) = "%02d:%02d".format(Locale.ENGLISH, minutes / 60, minutes % 60)
}
