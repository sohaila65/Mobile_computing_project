# Mobile_computing_project
A mobile Student Organizer and productivity application developed as a Mobile Computing course project, featuring progress analytics and daily reminders.

## Screenshots
### Student Organizer
| Home | Tasks | Courses | Timetable | Notes |
|--------------|--------------|--------------|--------------|--------------|
| <img src="docs/screenshots/android/home.jpeg" width="220"> | <img src="docs/screenshots/android/tasks.jpeg" width="220"> | <img src="docs/screenshots/android/courses.jpeg" width="220"> | <img src="docs/screenshots/android/timetable.jpeg" width="220"> | <img src="docs/screenshots/android/notes.jpeg" width="220"> |

### Flutter planner
| Pending tasks | Daily plan | Focus mode |
|---------------|---------------|------------|
| <img src="docs/screenshots/flutter/pendingTasks.jpeg" width="220"> | <img src="docs/screenshots/flutter/dailyPlan.jpeg" width="220"> | <img src="docs/screenshots/flutter/focusMode.jpeg" width="220"> |

### UI tests (Espresso)
| classes | packages |
|---------------|---------------|
| <img src="docs/screenshots/uiTests/classesUITest.png" width="500"> | <img src="docs/screenshots/uiTests/packagesUITest.png" width="500"> |

## How to run
1. Run Student Organizer:
- sync
- run on device

2. Run Flutter:(must run student organizer first to connect with it (to show real data))
- cd "C:\Users\Sarah Mohamed\StudentOrganizer\smart_study_planner"
- flutter pub get
- flutter devices
- flutter run -d your_device_code

3. Expresso Test: (must connect to device)
- .\gradlew connectedDebugAndroidTest
- start "app\build\reports\androidTests\connected\debug\index.html"
after test student organizer deleted,
so delete flutter app and rerun (step 1 & 2).
