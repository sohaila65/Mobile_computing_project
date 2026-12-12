package com.example.smart_study_planner

import android.content.ContentValues
import android.net.Uri
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    private val tasksUri: Uri =
        Uri.parse("content://com.example.studentorganizer.provider/tasks")

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "studentorganizer/tasks")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "getPendingTasks" -> Thread {
                        try {
                            val tasks = readTasks()
                            runOnUiThread { result.success(tasks) }
                        } catch (e: Exception) {
                            runOnUiThread { result.error("UNAVAILABLE", e.message, null) }
                        }
                    }.start()

                    "markCompleted" -> {
                        val id = call.argument<Int>("id")
                        if (id == null) {
                            result.error("BAD_ARGS", "id is required", null)
                        } else {
                            Thread {
                                try {
                                    val values = ContentValues().apply { put("isCompleted", true) }
                                    val rows = contentResolver.update(
                                        Uri.withAppendedPath(tasksUri, id.toString()),
                                        values, null, null
                                    )
                                    runOnUiThread { result.success(rows > 0) }
                                } catch (e: Exception) {
                                    runOnUiThread { result.error("UNAVAILABLE", e.message, null) }
                                }
                            }.start()
                        }
                    }

                    else -> result.notImplemented()
                }
            }
    }

    private fun readTasks(): List<Map<String, Any?>> {
        val cursor = contentResolver.query(tasksUri, null, null, null, null)
            ?: throw IllegalStateException("StudentOrganizer is not available")
        return cursor.use {
            val out = mutableListOf<Map<String, Any?>>()
            while (it.moveToNext()) {
                out.add(
                    mapOf(
                        "id" to it.getInt(it.getColumnIndexOrThrow("_id")),
                        "title" to it.getString(it.getColumnIndexOrThrow("title")),
                        "description" to it.getString(it.getColumnIndexOrThrow("description")),
                        "course" to it.getString(it.getColumnIndexOrThrow("courseName")),
                        "start" to it.getLong(it.getColumnIndexOrThrow("startMillis")),
                        "end" to it.getLong(it.getColumnIndexOrThrow("endMillis"))
                    )
                )
            }
            out
        }
    }
}