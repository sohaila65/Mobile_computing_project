import 'package:flutter/services.dart';

import '../models/study_task.dart';

/// Talks to the StudentOrganizer app through the native side (MethodChannel).
class StudentOrganizerGateway {
  static const _channel = MethodChannel('studentorganizer/tasks');

  /// Pending tasks of StudentOrganizer, or null when the app / permission is not available.
  Future<List<StudyTask>?> fetchPendingTasks() async {
    try {
      final raw = await _channel.invokeListMethod<Map<dynamic, dynamic>>(
        'getPendingTasks',
      );
      if (raw == null) return null;
      return raw.map((m) {
        final course = m['course'] as String;
        return StudyTask(
          id: m['id'] as int,
          title: m['title'] as String,
          course: course.isEmpty ? 'No course' : course,
          start: DateTime.fromMillisecondsSinceEpoch(m['start'] as int),
          end: DateTime.fromMillisecondsSinceEpoch(m['end'] as int),
        );
      }).toList();
    } on PlatformException {
      return null;
    } on MissingPluginException {
      return null;
    }
  }

  /// Marks the task as completed inside StudentOrganizer.
  Future<bool> markCompleted(int id) async {
    try {
      return await _channel.invokeMethod<bool>('markCompleted', {'id': id}) ??
          false;
    } on PlatformException {
      return false;
    } on MissingPluginException {
      return false;
    }
  }

  Future<bool> markIncomplete(int id) async {
    try {
      return await _channel.invokeMethod<bool>('markInCompleted', {'id': id}) ??
          false;
    } on PlatformException {
      return false;
    } on MissingPluginException {
      return false;
    }
  }
}
