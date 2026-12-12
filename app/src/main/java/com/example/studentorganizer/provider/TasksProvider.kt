package com.example.studentorganizer.provider

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.example.studentorganizer.data.AppDatabase
import com.example.studentorganizer.data.TaskDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Lets the companion Flutter app (Smart Study Planner) read the pending tasks and
 * mark one as completed. Nothing else can be changed through it.
 */
class TasksProvider : ContentProvider() {

    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(AUTHORITY, "tasks", TASKS)
        addURI(AUTHORITY, "tasks/#", TASK_ID)
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        if (matcher.match(uri) != TASKS) return null
        val ctx = context ?: return null

        return runBlocking {
            val coursesById = AppDatabase.getInstance(ctx).courseDao()
                .getAllCourses().first().associateBy { it.courseId }
            val tasks = TaskDatabase.getInstance(ctx).taskDao().getAllTasks().first()

            val cursor = MatrixCursor(COLUMNS)
            tasks
                .filter { task ->
                    val courseId = task.courseId
                    !task.isCompleted && (courseId == null || coursesById.containsKey(courseId))
                }
                .forEach { task ->
                    val courseName = task.courseId?.let { coursesById[it]?.courseName }.orEmpty()
                    cursor.addRow(
                        arrayOf<Any>(
                            task.taskId, task.title, task.description,
                            courseName, task.startMillis, task.endMillis
                        )
                    )
                }
            cursor
        }
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int {
        if (matcher.match(uri) != TASK_ID) return 0
        val completed = values?.getAsBoolean("isCompleted") ?: return 0
        val ctx = context ?: return 0
        val id = ContentUris.parseId(uri).toInt()

        return runBlocking {
            val dao = TaskDatabase.getInstance(ctx).taskDao()
            val task = dao.getAllTasks().first().firstOrNull { it.taskId == id }
                ?: return@runBlocking 0
            dao.updateTask(task.copy(isCompleted = completed))
            1
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun getType(uri: Uri): String? = when (matcher.match(uri)) {
        TASKS -> "vnd.android.cursor.dir/vnd.$AUTHORITY.task"
        TASK_ID -> "vnd.android.cursor.item/vnd.$AUTHORITY.task"
        else -> null
    }

    companion object {
        const val AUTHORITY = "com.example.studentorganizer.provider"
        private const val TASKS = 1
        private const val TASK_ID = 2
        private val COLUMNS =
            arrayOf("_id", "title", "description", "courseName", "startMillis", "endMillis")
    }
}