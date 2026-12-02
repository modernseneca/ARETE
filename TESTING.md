
# Verification

## ARETĒ 0.6.0

The signed redesign installed over 0.5.2 in the Windows Android 15 emulator. The emulator's stored app state had the same checksum immediately before and after the upgrade. The app and instrumentation packages compiled, Android instrumentation passed, and the native UI smoke suite passed.

Instrumentation covers the light and dark phases at the same UTC instant in different zones, daytime and evening boundaries, and backup restoration of widget visibility and order. The native UI suite also exercises habit progress, task creation, lesson completion and the dock destinations. Windows emulator checks exercised live palette and clock changes after changing the Android time zone, content moving under the dock, saved widget choices, philosopher-profile navigation and guide selection, and a 320 dp layout.

## ARETĒ 0.5.2

The contrast and large-text patch compiled on Windows and installed over 0.5.1 using the same signing key. The saved app-state file on the emulator had the same checksum immediately before and after the in-place update. The installed APK matched the signed local build. Native instrumentation and the complete UI smoke suite passed again on Android 15. At 320 dp, the inactive dock icons and text were visually reviewed over the photograph.

## ARETĒ 0.5.1

The Windows build used JDK 17, Gradle 8.9, Android Gradle Plugin 8.7.3, Android SDK 35 and Build Tools 34.0.0. Both APKs compiled. Android's APK signature verification passed, and the app installed and opened on the dedicated Android 15 (API 35) x86_64 emulator with Windows hardware acceleration.

### Passed on Windows

- All 14 host logic checks, Java syntax parsing, native-only structure checks and validation of the 15-guide corpus.
- Android instrumentation for daily habit counts, persistence, reminder records, EPUB text extraction, and restoring a battery setting and an expanded guide from a tracking backup.
- Native UI smoke sequence with animation enabled at the default phone size. It checked Today progress, stable count bounds during check-in and after a delay, navigation, habit persistence after relaunch, task creation, lesson completion and the Mind screen.
- Visual review of actual emulator captures from Today, Practice, Tasks, Academy and Mind.
- Native file picker import of a two-chapter DRM-free EPUB, reading both chapters, restoration of the second chapter after relaunch, and OpenGL rendering and touch rotation of the bundled, checksum-verified Marcus Aurelius scan. The default view is upright.

- The 320 dp profile and 1.5× text checks confirmed dock navigation and stable orb bounds. An offline cold launch retained the daily count. The battery setting persisted and paused the orbit motion. The narrow-device review identified the contrast and habit-label sizing issues addressed in 0.5.2.
- An evening notification appeared in the Android notification shade while the launcher was in the foreground. Android delivered it within the inexact alarm window.

The UI harness checks that Android wrote a fresh screen hierarchy before reading it. The test runner clears app data on the isolated emulator it targets.

### Other device coverage

Physical-device performance, older Android versions and screen readers require separate testing. See the current scope in [README.md](README.md) for feature limits.

## ARETĒ 0.5.0 baseline

The source checkout matched commit 6a49406bcc1f883935b2176f997222dd40736101. The signed APK from GitHub Actions run 46959753573 passed native instrumentation and UI smoke on GitHub. On Windows, the original baseline app installed and opened, habit state persisted across restart, the task form opened through the Create action, an EPUB imported and resumed at the saved chapter, and the bundled sculpture rendered and responded to dragging. The local review identified the scan's sideways default orientation. [GitHub Actions baseline](https://github.com/modernseneca/ARETE/actions/runs/46959753573)
