import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../state/planner_state.dart';
import '../utils/format.dart';
import 'focus_screen.dart';

class DailyPlanScreen extends StatelessWidget {
  const DailyPlanScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final state = context.watch<PlannerState>();
    final plan = state.plan;

    return Scaffold(
      appBar: AppBar(
        title: const Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.calendar_today),
            SizedBox(width: 8),
            Text('My daily plan'),
          ],
        ),
        backgroundColor: const Color.fromARGB(255, 87, 94, 135),
        iconTheme: const IconThemeData(color: Colors.white),
      ),
      body: plan.isEmpty
          ? const Center(
              child: Padding(
                padding: EdgeInsets.all(24),
                child: Text(
                  'Your plan is empty. Tick tasks in the Pending tab first.',
                  textAlign: TextAlign.center,
                ),
              ),
            )
          : Column(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 4),
                  child: Row(
                    children: [
                      const Icon(Icons.timer_outlined),
                      const SizedBox(width: 8),
                      Text(
                        'Studied so far: ${formatDuration(state.totalStudiedSeconds)}',
                      ),
                    ],
                  ),
                ),
                Expanded(
                  child: ReorderableListView.builder(
                    itemCount: plan.length,
                    onReorder: (oldIndex, newIndex) => context
                        .read<PlannerState>()
                        .reorderPlan(oldIndex, newIndex),
                    itemBuilder: (context, index) {
                      final task = plan[index];
                      return ListTile(
                        key: ValueKey(task.id),
                        leading: CircleAvatar(child: Text('${index + 1}')),
                        title: Text(
                          task.title,
                          style: task.isCompleted
                              ? const TextStyle(
                                  decoration: TextDecoration.lineThrough,
                                )
                              : null,
                        ),
                        subtitle: Text(
                          '${task.course} · ${formatDuration(task.studiedSeconds)} studied',
                        ),
                        trailing: IconButton.filledTonal(
                          icon: const Icon(Icons.play_arrow),
                          tooltip: 'Start focus',
                          onPressed: () => Navigator.of(context).push(
                            MaterialPageRoute(
                              builder: (_) => FocusScreen(taskId: task.id),
                            ),
                          ),
                        ),
                      );
                    },
                  ),
                ),
              ],
            ),
    );
  }
}
