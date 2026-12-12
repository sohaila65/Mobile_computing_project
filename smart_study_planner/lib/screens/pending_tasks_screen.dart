import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../state/planner_state.dart';
import '../utils/format.dart';

class PendingTasksScreen extends StatelessWidget {
  const PendingTasksScreen({super.key, required this.onStartPlanning});

  final VoidCallback onStartPlanning;

  @override
  Widget build(BuildContext context) {
    final state = context.watch<PlannerState>();
    final tasks = state.pendingTasks;
    final hasSelection = state.plan.isNotEmpty;

    return Scaffold(
      appBar: AppBar(
        title: const Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.checklist),
            SizedBox(width: 8),
            Text('Pending tasks'),
          ],
        ),
        backgroundColor: const Color.fromARGB(255, 87, 94, 135),
        iconTheme: const IconThemeData(color: Colors.white),
      ),
      body: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (!state.isLinked)
            const Padding(
              padding: EdgeInsets.fromLTRB(16, 12, 16, 0),
              child: Text('Showing demo data'),
            ),
          if (tasks.isEmpty)
            const Expanded(
              child: Center(child: Text('All done! No pending tasks.')),
            )
          else ...[
            const Padding(
              padding: EdgeInsets.fromLTRB(16, 12, 16, 4),
              child: Text(
                'Tick the tasks you want to finish today',
                style: TextStyle(fontWeight: FontWeight.bold),
              ),
            ),
            Expanded(
              child: ListView.builder(
                itemCount: tasks.length,
                itemBuilder: (context, index) {
                  final task = tasks[index];
                  return CheckboxListTile(
                    value: task.inTodayPlan,
                    onChanged: (_) =>
                        context.read<PlannerState>().toggleInPlan(task.id),
                    title: Text(task.title),
                    subtitle: Text(
                      '${task.course} · ${formatDateTime(task.start)}',
                    ),
                  );
                },
              ),
            ),
          ],
          SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: SizedBox(
                width: double.infinity,
                child: FilledButton.icon(
                  onPressed: hasSelection ? onStartPlanning : null,
                  icon: const Icon(Icons.play_arrow),
                  label: const Text("Start today's planning"),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
