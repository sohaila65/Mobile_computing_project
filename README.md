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

## AI Student Assistant (Gemini)
An AI chat inside Student Organizer (Home -> "Ask the Student Assistant"). It knows the student's courses, tasks, timetable and notes (read live from Room) and answers in the language the student writes in.

**Set up the API key**
1. Get a free key at https://aistudio.google.com/apikey
2. Open `local.properties` (project root, same folder as `settings.gradle.kts`) and add:
   `GEMINI_API_KEY=your_real_key`
   (see `local.properties.example`; the file is git-ignored so the key is never committed)
3. Sync Gradle and run the app again.

Until a key is added the chat opens normally and shows a "not set up yet" message.
To use another model, change `GeminiConfig.MODEL` in `ai/GeminiClient.kt`.

| File (`app/src/main/java/com/example/studentorganizer/`) | Purpose |
|---|---|
| `ai/GeminiClient.kt` | REST call to Gemini + error mapping |
| `ai/StudentAssistantPrompt.kt` | System Prompt (Student Assistant role and rules) |
| `ai/StudyContextBuilder.kt` | Builds the live data snapshot sent with each question |
| `ai/ChatViewModel.kt` | Chat state, history, Loading and Errors |
| `ai/ChatAdapter.kt`, `ai/SimpleMarkdown.kt` | Message bubbles (user / assistant / loading / error) |
| `AiChatFragment.kt` | Chat screen |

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
### Unit Tests (JUnit & Mockito)

Unit tests were added to verify the business rules and repository operations of the Student Organizer application.

#### Test Screenshots

| Test 1 | Test 2 |
|---|---|
| <img src="docs/screenshots/unitTests/test.png" width="400"> | <img src="docs/screenshots/unitTests/test2.png" width="400"> |

| Test 3 | Test 4 |
|---|---|
| <img src="docs/screenshots/unitTests/test3.png" width="400"> | <img src="docs/screenshots/unitTests/test4.png" width="400"> |

| Test 5 | Test 6 |
|---|---|
| <img src="docs/screenshots/unitTests/test5.png" width="400"> | <img src="docs/screenshots/unitTests/test6.png" width="400"> |

#### Test Execution

<img src="docs/screenshots/unitTests/test7.png" width="600">

Run the unit tests using:

```bash
.\gradlew.bat :app:testDebugUnitTest
```

All unit tests passed successfully.