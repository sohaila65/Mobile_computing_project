String two(int n) => n.toString().padLeft(2, '0');

String formatDateTime(DateTime d) =>
    '${d.day}/${d.month} ${two(d.hour)}:${two(d.minute)}';

String formatDuration(int seconds) {
  final h = seconds ~/ 3600;
  final m = (seconds % 3600) ~/ 60;
  final s = seconds % 60;
  if (h > 0) return '${h}h ${two(m)}m';
  return '${two(m)}:${two(s)}';
}
