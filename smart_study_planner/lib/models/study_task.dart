class StudyTask {
  const StudyTask({
    required this.id,
    required this.title,
    required this.course,
    required this.start,
    required this.end,
    this.isCompleted = false,
    this.inTodayPlan = false,
    this.planOrder = 0,
    this.studiedSeconds = 0,
  });

  final int id;
  final String title;
  final String course;
  final DateTime start;
  final DateTime end;
  final bool isCompleted;
  final bool inTodayPlan;
  final int planOrder;
  final int studiedSeconds;

  /// المهمة نفسها لا تتغير (final)، فبنعمل نسخة جديدة بالقيمة المتغيرة.
  StudyTask copyWith({
    bool? isCompleted,
    bool? inTodayPlan,
    int? planOrder,
    int? studiedSeconds,
  }) {
    return StudyTask(
      id: id,
      title: title,
      course: course,
      start: start,
      end: end,
      isCompleted: isCompleted ?? this.isCompleted,
      inTodayPlan: inTodayPlan ?? this.inTodayPlan,
      planOrder: planOrder ?? this.planOrder,
      studiedSeconds: studiedSeconds ?? this.studiedSeconds,
    );
  }

  Map<String, dynamic> toJson() => {
    'id': id,
    'title': title,
    'course': course,
    'start': start.millisecondsSinceEpoch,
    'end': end.millisecondsSinceEpoch,
    'isCompleted': isCompleted,
    'inTodayPlan': inTodayPlan,
    'planOrder': planOrder,
    'studiedSeconds': studiedSeconds,
  };

  factory StudyTask.fromJson(Map<String, dynamic> json) => StudyTask(
    id: json['id'] as int,
    title: json['title'] as String,
    course: json['course'] as String,
    start: DateTime.fromMillisecondsSinceEpoch(json['start'] as int),
    end: DateTime.fromMillisecondsSinceEpoch(json['end'] as int),
    isCompleted: json['isCompleted'] as bool,
    inTodayPlan: json['inTodayPlan'] as bool,
    planOrder: json['planOrder'] as int,
    studiedSeconds: json['studiedSeconds'] as int,
  );
}
