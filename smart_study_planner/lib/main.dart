import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import 'data/student_organizer_gateway.dart';
import 'data/task_repository.dart';
import 'screens/daily_plan_screen.dart';
import 'screens/pending_tasks_screen.dart';
import 'state/planner_state.dart';
import 'utils/notification_service.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await NotificationService.instance.init();
  final state = PlannerState(TaskRepository(), StudentOrganizerGateway());
  await state.load();
  runApp(
    ChangeNotifierProvider.value(value: state, child: const StudentFocusApp()),
  );
}

class StudentFocusApp extends StatelessWidget {
  const StudentFocusApp({super.key});

  @override
  Widget build(BuildContext context) {
    const seed = Color(0xFF4355B9);
    return MaterialApp(
      title: 'Study Time',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        useMaterial3: true,
        colorScheme: ColorScheme.fromSeed(seedColor: seed),
      ),
      darkTheme: ThemeData(
        useMaterial3: true,
        colorScheme: ColorScheme.fromSeed(
          seedColor: seed,
          brightness: Brightness.dark,
        ),
      ),
      home: const HomeShell(),
    );
  }
}

class HomeShell extends StatefulWidget {
  const HomeShell({super.key});

  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> with WidgetsBindingObserver {
  int _index = 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  /// Every time the app comes back to the foreground, re-read the tasks.
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      context.read<PlannerState>().load();
    }
  }

  @override
  Widget build(BuildContext context) {
    final pages = [
      PendingTasksScreen(onStartPlanning: () => setState(() => _index = 1)),
      const DailyPlanScreen(),
    ];
    return Scaffold(
      body: pages[_index],
      bottomNavigationBar: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: const [
          NavigationDestination(icon: Icon(Icons.checklist), label: 'Pending'),
          NavigationDestination(icon: Icon(Icons.today), label: 'My plan'),
        ],
      ),
    );
  }
}
