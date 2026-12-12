import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:provider/provider.dart';

import '../state/planner_state.dart';
import '../utils/format.dart';
import '../utils/notification_service.dart';

class FocusScreen extends StatefulWidget {
  const FocusScreen({super.key, required this.taskId});

  final int taskId;

  @override
  State<FocusScreen> createState() => _FocusScreenState();
}

class _FocusScreenState extends State<FocusScreen> {
  static const _presetMinutes = [15, 25, 30, 45, 60];

  Timer? _timer;
  int _targetSeconds = 25 * 60; // 0 = free stopwatch
  int _elapsed = 0;
  int _elapsedBefore = 0;
  DateTime? _segmentStart;

  bool get _running => _timer != null;
  bool get _countdown => _targetSeconds > 0;
  bool get _finished => _countdown && _elapsed >= _targetSeconds;
  int get _remaining => _targetSeconds - _elapsed;

  int _currentElapsed() =>
      _elapsedBefore + DateTime.now().difference(_segmentStart!).inSeconds;

  void _start(String title) {
    _segmentStart = DateTime.now();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) => _tick());
    if (_countdown) {
      NotificationService.instance.scheduleTimerEnd(
        Duration(seconds: _remaining),
        title,
      );
    }
    setState(() {});
  }

  void _pause() {
    _elapsed = _currentElapsed();
    _elapsedBefore = _elapsed;
    _timer?.cancel();
    _timer = null;
    NotificationService.instance.cancelTimerEnd();
    setState(() {});
  }

  void _tick() {
    final e = _currentElapsed();
    if (_countdown && e >= _targetSeconds) {
      _timer?.cancel();
      _timer = null;
      _elapsed = _targetSeconds;
      _elapsedBefore = _targetSeconds;
      HapticFeedback.vibrate();
      setState(() {});
      _showFinishedDialog();
    } else {
      setState(() => _elapsed = e);
    }
  }

  Future<void> _showFinishedDialog() {
    return showDialog<void>(
      context: context,
      builder: (_) => AlertDialog(
        icon: const Icon(Icons.alarm),
        title: const Text("Time's up!"),
        content: const Text('Great focus session. Save your time below.'),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: const Text('OK'),
          ),
        ],
      ),
    );
  }

  void _selectDuration(int minutes) {
    setState(() => _targetSeconds = minutes * 60);
  }

  Future<void> _finish({required bool completed}) async {
    if (_running) _elapsed = _currentElapsed();
    _timer?.cancel();
    _timer = null;
    NotificationService.instance.cancelTimerEnd();
    final state = context.read<PlannerState>();
    if (_elapsed > 0) await state.addStudyTime(widget.taskId, _elapsed);
    if (completed) await state.complete(widget.taskId);
    if (mounted) Navigator.of(context).pop();
  }

  Future<void> _uncomplete() async {
    _timer?.cancel();
    _timer = null;
    NotificationService.instance.cancelTimerEnd();
    final state = context.read<PlannerState>();
    if (_elapsed > 0) await state.addStudyTime(widget.taskId, _elapsed);
    await state.uncomplete(widget.taskId);
    if (mounted) Navigator.of(context).pop();
  }

  @override
  void dispose() {
    _timer?.cancel();
    NotificationService.instance.cancelTimerEnd();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final task = context.watch<PlannerState>().taskById(widget.taskId);
    final theme = Theme.of(context);
    final canPickDuration = !_running && _elapsed == 0;
    final shown = _countdown ? _remaining : _elapsed;

    return Scaffold(
      appBar: AppBar(
        title: const Row(
          mainAxisSize: MainAxisSize.min,
          children: [Icon(Icons.timer), SizedBox(width: 8), Text('Focus mode')],
        ),
        backgroundColor: const Color.fromARGB(255, 87, 94, 135),
        iconTheme: const IconThemeData(color: Colors.white),
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(24),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              task.title,
              style: theme.textTheme.headlineSmall,
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: 4),
            Text(
              '${task.course} · previously ${formatDuration(task.studiedSeconds)}',
              style: theme.textTheme.bodyMedium,
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: 24),
            Wrap(
              alignment: WrapAlignment.center,
              spacing: 8,
              children: [
                for (final m in _presetMinutes)
                  ChoiceChip(
                    label: Text('$m min'),
                    selected: _targetSeconds == m * 60,
                    onSelected: canPickDuration
                        ? (_) => _selectDuration(m)
                        : null,
                  ),
                ChoiceChip(
                  label: const Text('Free'),
                  selected: _targetSeconds == 0,
                  onSelected: canPickDuration
                      ? (_) => _selectDuration(0)
                      : null,
                ),
              ],
            ),
            const SizedBox(height: 32),
            Text(
              formatDuration(shown),
              style: theme.textTheme.displayLarge,
              textAlign: TextAlign.center,
            ),
            if (_countdown) ...[
              const SizedBox(height: 16),
              LinearProgressIndicator(value: _elapsed / _targetSeconds),
            ],
            const SizedBox(height: 32),
            FilledButton.icon(
              onPressed: _finished
                  ? null
                  : (_running ? _pause : () => _start(task.title)),
              icon: Icon(_running ? Icons.pause : Icons.play_arrow),
              label: Text(_running ? 'Pause' : 'Start'),
            ),
            const SizedBox(height: 12),
            OutlinedButton(
              onPressed: () => _finish(completed: false),
              child: const Text('Save time and exit'),
            ),
            const SizedBox(height: 12),
            task.isCompleted
                ? FilledButton.tonal(
                    onPressed: _uncomplete,
                    child: const Text('Mark task as not completed'),
                  )
                : FilledButton.tonal(
                    onPressed: () => _finish(completed: true),
                    child: const Text('Mark task as completed'),
                  ),
          ],
        ),
      ),
    );
  }
}
