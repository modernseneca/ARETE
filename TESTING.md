# Verification report — 0.5.0

## Executed in the authoring environment

`bash tools/check_host.sh`

- 14 Java host logic checks passed (active/archived habits, progress, streaks, timer rounding, dates/time, safe EPUB relative paths, geometry and malformed STL validation).
- JDK compiler parsed all 12 native Java source files (including the instrumentation runner). This is syntax parsing only, not Android API type checking or a Gradle build.
- Android XML parsed successfully; philosophy corpus counts confirmed; no HTML assets or WebView imports found.

## Provided, but NOT executed here

`NativeChecks` instrumentation verifies Android JSON state persistence, check-in calculations, reminder scheduling records and EPUB parsing/sanitisation in an isolated emulator. `tests/emulator_smoke.py` verifies Today check-in, stable orb bounds after interaction and over time, navigation, persistence after force-stop/relaunch, task creation, lesson completion, and Mind screen. It collects actual device screenshots and logs. GitHub Actions is configured to run both test suites before publishing the debug APK artifact.

The SDK, Gradle, adb, emulator and `/dev/kvm` were unavailable; downloads of the SDK/Gradle failed due to blocked DNS/network access. There is no claim of compiled APK validity, emulator pass, GL rendering, UI visual parity, physical-device or reminder delivery success.

## Manual checks after CI

1. Install the successful native APK on Android 12–15+; verify status/navigation bar insets and keyboard behaviour.
2. Open Today on a 320–430 dp phone and in landscape. Complete habits repeatedly; confirm the orb and its container stay the same height. Scroll content beneath the dock; check sampled blur and active indicator. Toggle reduced motion. Leave/return to the app and check animation stops/resumes appropriately.
3. Create/edit/archive a habit, schedule a reminder, set a dated task with reminder, set a goal and increment it. Test notifications with battery optimisation, device reboot and timezone change. Verify completion suppresses a future habit reminder.
4. Start and complete a focus session, background the app, relaunch, and verify focus minutes are not counted twice.
5. Select each philosopher, mark lessons complete, save/read a guided reflection, and ensure content persists after restart.
6. Import a DRM-free EPUB; verify reading, font size, navigation and saved position; reject corrupted/encrypted/oversize files. Restore a V4 backup, reimport books, and compare tracking data.
7. Open Academy → Gallery, drag the portico or imported model, change axis, reset, leave and return, background the app, and test a large museum scan. Verify no GL-related crash or layout growth. If a scan fails to download, check the fallback is labelled accurately.
8. Check TalkBack, enlarged font settings, contrast, tap targets, Android 8/11 blur fallback and Android 12+ blur performance. Review actual screenshots and correct design issues before considering production release.
