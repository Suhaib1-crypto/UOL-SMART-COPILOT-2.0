# UOL Copilot

An Android app that keeps a University of Lahore student's **SLATE** and **SAP** information in one place and tells them what needs attention: deadlines, quizzes, attendance, timetable and marks.

The student signs in once. After that, the app reads their data in the background and sends a notification when something new or urgent appears.

> Unofficial student project. It is not an official University of Lahore product.

**Download:** https://uol-copilot-site.vercel.app
**Source code:** this repository

---

## What it does

### SLATE
- Reads the courses of the **current semester** and every activity inside them: assignments, quizzes, files, folders, links, discussions and marks.
- Shows what is **still to do** and what is **done** in each course, with a direct link to every activity.
- Shows **overdue** work, work **to submit**, and the **most urgent** tasks first, with an estimate of how long each usually takes.
- **Upload helper:** pick a file and the app suggests which assignment it belongs to, then opens that assignment's submission page with the file ready to attach.

### SAP
- Reads attendance, timetable, registered courses, results, transcript and fee pages.
- Shows today's and tomorrow's classes and the attendance percentage of every subject.
- Marks the classes that matter most, for example when attendance is already low.

### Notifications
- **Quiz alerts** 1 hour and 15 minutes before a quiz, opening the quiz page directly.
- **Deadline reminders** 24 hours before an assignment or quiz is due.
- **New activity** alerts, including how long the task usually takes.
- **Marks** and **announcement** alerts.
- **Attendance warning** for the next day's class when attendance is short (after the evening SAP update).

### Look and feel
- 4 simple themes (Black, White, Blue, Pink).
- 8 animated themes (Mountain Dawn, Night City, Deep Ocean, Space, Cherry Blossom, Pastel Garden, Rose Sky, Forest Morning).

---

## How it works

| Part | How |
| --- | --- |
| Sign-in | The student enters their ID and password once and agrees to let the app save them. The app then signs in to SLATE and SAP itself, in a hidden browser, whenever a session expires. |
| SLATE sync | Every ~15 minutes in the background (Android WorkManager), and every time the app opens. |
| SAP sync | Once a day around 6 PM, and on demand. SAP pages are opened in a hidden browser and read. |
| Storage | Everything is stored **only on the phone**, in Android encrypted storage. |
| Server | **None.** The app talks directly to SLATE and SAP. |

## Privacy

- The ID and password are saved only on the student's phone, encrypted with the Android Keystore.
- They are sent only to SLATE and SAP.
- There is no backend, no analytics and no third-party service.
- **Sign out** in Settings deletes everything the app saved.

---

## Tech stack

- Kotlin, Android (min SDK 26)
- WebView for sign-in and for reading SAP pages
- WorkManager for background sync, AlarmManager for quiz alerts
- EncryptedSharedPreferences for secure storage
- HTML, CSS and inline SVG for the dashboard and the animated themes
- GitHub Actions builds the APK and publishes it as a release
- Vercel hosts the download page (`site/`)

## Project structure

```
app/            Android app
  src/main/java/pk/uolcopilot/
    MainActivity.kt     dashboard, tabs, courses, upload helper
    SignInActivity.kt   first-run sign-in and terms
    LoginActivity.kt    in-app browser for SLATE / SAP
    Slate.kt            SLATE reader
    SapSync.kt          hidden SAP refresh
    SyncWorker.kt       background sync and notifications
    Alerts.kt           attendance and timetable alerts
    Themes.kt, Fx.kt    themes and animated backgrounds
site/           Vercel download page
.github/        workflow that builds and releases the APK
```

## Install

1. Open the download page on an Android phone and tap **Download Android App (APK)**.
2. Open the file and allow installing from this source if Android asks.
3. Open the app, enter your ID and password, accept the terms and sign in to SLATE and SAP once.

Every push to this repository builds a new APK. The download link always points to the **latest release**, so the same link keeps working after updates. To update, download and install the new APK over the old one.

## Build from source

```bash
gradle assembleDebug
```

The APK is created at `app/build/outputs/apk/debug/app-debug.apk`. Requires JDK 17 and the Android SDK.

## Limitations

- Android only.
- Android decides exactly when background work runs, so updates can be a few minutes late, and some phones restrict background activity to save battery.
- SAP pages are read by the app as a student would use them. If the university changes those pages, the SAP part may need an update.
- Attendance and timetable parsing depends on how SAP presents the data.

## Roadmap

- Attendance planner (how many classes can be skipped)
- CGPA calculator
- Exam countdown
- Home screen widget
- Fee reminders
