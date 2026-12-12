import 'package:flutter/foundation.dart';

import '../data/student_organizer_gateway.dart';
import '../data/task_repository.dart';
import '../models/study_task.dart';

class PlannerState extends ChangeNotifier {
  PlannerState(this._repo, this._gateway);

  final TaskRepository _repo;
  final StudentOrganizerGateway _gateway;

  List<StudyTask> _tasks = [];
  bool _linked = false;

  /// true when tasks come from StudentOrganizer, false when demo data is shown.
  bool get isLinked => _linked;

  List<StudyTask> get pendingTasks =>
      _tasks.where((t) => !t.isCompleted).toList();

  List<StudyTask> get plan {
    final list = _tasks.where((t) => t.inTodayPlan).toList();
    list.sort((a, b) => a.planOrder.compareTo(b.planOrder));
    return list;
  }

  int get totalStudiedSeconds =>
      _tasks.fold(0, (sum, t) => sum + t.studiedSeconds);

  StudyTask taskById(int id) => _tasks.firstWhere((t) => t.id == id);

  /// Reads the tasks from StudentOrganizer (or demo data) and re-applies our saved plan/time.
  Future<void> load() async {
    final remote = await _gateway.fetchPendingTasks();
    _linked = remote != null;
    final saved = await _repo.load(linked: _linked);

    if (remote == null) {
      _tasks = saved.isEmpty ? _repo.sampleTasks() : saved;
    } else {
      final savedById = {for (final t in saved) t.id: t};
      final remoteIds = {for (final t in remote) t.id};
      final merged = [
        for (final t in remote) _withSavedData(t, savedById[t.id]),
      ];
      // Tasks we finished here are no longer "pending" there, but keep their study time.
      final finished = saved.where(
        (t) => t.isCompleted && !remoteIds.contains(t.id),
      );
      _tasks = [...merged, ...finished];
    }
    notifyListeners();
  }

  StudyTask _withSavedData(StudyTask fresh, StudyTask? saved) {
    if (saved == null) return fresh;
    return fresh.copyWith(
      isCompleted: saved.isCompleted,
      inTodayPlan: saved.inTodayPlan,
      planOrder: saved.planOrder,
      studiedSeconds: saved.studiedSeconds,
    );
  }

  Future<void> _save() => _repo.save(_tasks, linked: _linked);

  Future<void> _update(int id, StudyTask Function(StudyTask) change) async {
    _tasks = [for (final t in _tasks) t.id == id ? change(t) : t];
    notifyListeners();
    await _save();
  }

  Future<void> toggleInPlan(int id) {
    final task = taskById(id);
    final nextOrder = plan.length;
    return _update(
      id,
      (t) => t.copyWith(inTodayPlan: !task.inTodayPlan, planOrder: nextOrder),
    );
  }

  Future<void> reorderPlan(int oldIndex, int newIndex) async {
    if (newIndex > oldIndex) newIndex -= 1;
    final list = plan;
    final moved = list.removeAt(oldIndex);
    list.insert(newIndex, moved);
    _tasks = [
      for (final t in _tasks)
        if (list.any((p) => p.id == t.id))
          t.copyWith(planOrder: list.indexWhere((p) => p.id == t.id))
        else
          t,
    ];
    notifyListeners();
    await _save();
  }

  Future<void> addStudyTime(int id, int seconds) => _update(
    id,
    (t) => t.copyWith(studiedSeconds: t.studiedSeconds + seconds),
  );

  /// Completes the task here AND inside StudentOrganizer (when linked).
  Future<void> complete(int id) async {
    await _update(id, (t) => t.copyWith(isCompleted: true));
    if (_linked) await _gateway.markCompleted(id);
  }

  /// Reopens the task here AND inside StudentOrganizer (when linked).
  Future<void> uncomplete(int id) async {
    await _update(id, (t) => t.copyWith(isCompleted: false));
    if (_linked) await _gateway.markIncomplete(id);
  }
}
