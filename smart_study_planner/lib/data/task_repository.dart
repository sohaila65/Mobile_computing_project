import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import '../models/study_task.dart';

/// Saves OUR data (today's plan, study time). The tasks themselves come from StudentOrganizer.
class TaskRepository {
  static const _linkedKey = 'study_tasks_linked_v1';
  static const _demoKey = 'study_tasks_demo_v1';

  String _key(bool linked) => linked ? _linkedKey : _demoKey;

  Future<List<StudyTask>> load({required bool linked}) async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_key(linked));
    if (raw == null) return [];
    final list = jsonDecode(raw) as List<dynamic>;
    return list
        .map((e) => StudyTask.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<void> save(List<StudyTask> tasks, {required bool linked}) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(
      _key(linked),
      jsonEncode(tasks.map((t) => t.toJson()).toList()),
    );
  }

  /// Demo data, used only when StudentOrganizer is not installed.
  List<StudyTask> sampleTasks() {
    final now = DateTime.now();
    DateTime at(int days, int hour) =>
        DateTime(now.year, now.month, now.day + days, hour);

    return [
      StudyTask(
        id: 1,
        title: 'Design UI wireframes',
        course: 'Mobile Computing',
        start: at(0, 10),
        end: at(0, 18),
      ),
      StudyTask(
        id: 2,
        title: 'Prepare for midterm',
        course: 'IOT',
        start: at(2, 9),
        end: at(2, 12),
      ),
      StudyTask(
        id: 3,
        title: 'Write lab report',
        course: 'Databases',
        start: at(1, 14),
        end: at(1, 16),
      ),
      StudyTask(
        id: 4,
        title: 'Read chapter 5',
        course: 'Mobile Computing',
        start: at(0, 16),
        end: at(0, 18),
      ),
      StudyTask(
        id: 5,
        title: 'Practice SQL queries',
        course: 'Databases',
        start: at(3, 11),
        end: at(3, 13),
      ),
    ];
  }
}
