package com.example.studentorganizer.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Gemini `functionDeclarations` schema definitions for the Student Assistant agent.
 *
 * Keeping declarations together makes it easy to inspect every tool exposed to the model
 * and verify its description, types, and `required` list.
 */
object ToolDeclarations {

    const val GET_TASKS = "get_tasks"
    const val GET_COURSES = "get_courses"
    const val GET_TIMETABLE = "get_timetable"
    const val ADD_TASK = "add_task"
    const val COMPLETE_TASK = "complete_task"
    const val DELETE_TASK = "delete_task"
    const val ADD_TIMETABLE_ENTRY = "add_timetable_entry"

    /** Returns the `tools` JSONArray expected by the Gemini `generateContent` REST endpoint. */
    fun buildTools(): JSONArray {
        val declarations = JSONArray()
            .put(getTasksDeclaration())
            .put(getCoursesDeclaration())
            .put(getTimetableDeclaration())
            .put(addTaskDeclaration())
            .put(completeTaskDeclaration())
            .put(deleteTaskDeclaration())
            .put(addTimetableEntryDeclaration())

        return JSONArray().put(JSONObject().put("functionDeclarations", declarations))
    }

    private fun getTasksDeclaration() = declaration(
        name = GET_TASKS,
        description = "Lists the student's tasks from the live database, including taskId, title, course, start, end, status, and description. Use this before answering questions about tasks or before completing/deleting a task when you need its taskId.",
        properties = JSONObject()
            .put(
                "filter",
                stringProp(
                    description = "Which tasks to return.",
                    enumValues = listOf("open", "completed", "overdue", "all")
                )
            )
            .put(
                "course",
                stringProp("Optional course name or course code to filter tasks by.")
            ),
        required = listOf("filter")
    )

    private fun getCoursesDeclaration() = declaration(
        name = GET_COURSES,
        description = "Lists all enrolled courses with courseId, name, code, instructor, and credit hours.",
        properties = JSONObject(),
        required = emptyList()
    )

    private fun getTimetableDeclaration() = declaration(
        name = GET_TIMETABLE,
        description = "Lists weekly timetable class sessions from the live database, optionally filtered to a single weekday.",
        properties = JSONObject()
            .put(
                "day",
                stringProp(
                    description = "Optional weekday name to filter by.",
                    enumValues = listOf(
                        "Sunday", "Monday", "Tuesday", "Wednesday",
                        "Thursday", "Friday", "Saturday"
                    )
                )
            ),
        required = emptyList()
    )

    private fun addTaskDeclaration() = declaration(
        name = ADD_TASK,
        description = "Creates a new task in the student's database. Dates must be ISO-8601 local date-time in the format yyyy-MM-dd'T'HH:mm. If the student did not give an end date/time, ask them before calling this tool.",
        properties = JSONObject()
            .put("title", stringProp("Short, clear title for the task."))
            .put("start", stringProp("Optional start date-time in yyyy-MM-dd'T'HH:mm format. Omit to default to the next full hour."))
            .put("end", stringProp("Required deadline/end date-time in yyyy-MM-dd'T'HH:mm format. Must be after start."))
            .put("course", stringProp("Optional course name or code to link this task to."))
            .put("description", stringProp("Optional notes or details for the task.")),
        required = listOf("title", "end")
    )

    private fun completeTaskDeclaration() = declaration(
        name = COMPLETE_TASK,
        description = "Marks an existing task as completed or reopens it. Call get_tasks first if you do not know the exact taskId.",
        properties = JSONObject()
            .put("taskId", intProp("The numeric ID of the task returned by get_tasks."))
            .put("completed", boolProp("True to mark as completed, false to mark as open again. Defaults to true.")),
        required = listOf("taskId")
    )

    private fun deleteTaskDeclaration() = declaration(
        name = DELETE_TASK,
        description = "Permanently deletes an existing task by taskId. The app automatically asks the user to confirm before executing this tool.",
        properties = JSONObject()
            .put("taskId", intProp("The numeric ID of the task returned by get_tasks.")),
        required = listOf("taskId")
    )

    private fun addTimetableEntryDeclaration() = declaration(
        name = ADD_TIMETABLE_ENTRY,
        description = "Adds a weekly class session to the student's timetable. Rejects invalid times and overlapping clashes with existing sessions.",
        properties = JSONObject()
            .put("course", stringProp("Course name or code for this class session."))
            .put(
                "day",
                stringProp(
                    description = "Day of the week for the session.",
                    enumValues = listOf(
                        "Sunday", "Monday", "Tuesday", "Wednesday",
                        "Thursday", "Friday", "Saturday"
                    )
                )
            )
            .put("startTime", stringProp("Start time in 24-hour HH:mm format, e.g. 09:00."))
            .put("endTime", stringProp("End time in 24-hour HH:mm format, e.g. 10:30. Must be after startTime."))
            .put("location", stringProp("Optional room or building location.")),
        required = listOf("course", "day", "startTime", "endTime")
    )

    private fun declaration(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject {
        val parameters = JSONObject()
            .put("type", "OBJECT")
            .put("properties", properties)
        if (required.isNotEmpty()) {
            parameters.put("required", JSONArray(required))
        }
        return JSONObject()
            .put("name", name)
            .put("description", description)
            .put("parameters", parameters)
    }

    private fun stringProp(description: String, enumValues: List<String>? = null): JSONObject =
        JSONObject()
            .put("type", "STRING")
            .put("description", description)
            .apply {
                if (!enumValues.isNullOrEmpty()) put("enum", JSONArray(enumValues))
            }

    private fun intProp(description: String): JSONObject =
        JSONObject()
            .put("type", "INTEGER")
            .put("description", description)

    private fun boolProp(description: String): JSONObject =
        JSONObject()
            .put("type", "BOOLEAN")
            .put("description", description)
}
