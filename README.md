# ARETĒ — The Art of Living · 0.6.0

ARETĒ is a native, offline-first personal discipline and philosophy app for Android 8.0 and newer. It uses Android Views, Canvas, OpenGL ES and local storage. There are no accounts, ads, analytics or in-app network requests.

## The app

- **Today** is a customizable board for habit check-ins, Focus, Rhythm, daily reflection, plans, commitments and tasks. Customize Today lets you hide, reorder or restore the default widgets. The greeting, clock and appearance follow the device time zone.
- **Practice** supports custom daily habits, reminders, dated tasks, goals, check-in history and streaks. Trading habits track following a plan and other behaviour.
- **Academy** includes full-page profiles for 15 philosophical guides, nine lessons, a private EPUB bookshelf and a touch-controlled 3D sculpture studio. Guide reflections and direct quotations carry source labels. For thinkers whose works are lost, profiles identify the surviving testimony.
- **Mind** includes five guided reflection exercises and a private journal. The exercises are educational.
- **Settings** includes reduced motion, battery saver, notification controls and local tracking backup and restore. Tracking and journals use app-private storage. Exported JSON contains personal information and should be kept private.

See [the changelog](CHANGELOG.md), [design and asset credits](DESIGN.md) and [verification report](TESTING.md).

## Build

Use JDK 17, Gradle 8.9, Android Gradle Plugin 8.7.3, Android SDK 35 and Android Build Tools 34.0.0. Set `ANDROID_HOME` to your Android SDK and put its platform-tools on your path. Open the project in Android Studio or build with the command line.

```sh
bash tools/check_host.sh
python3 tools/fetch_museum_scan.py
gradle --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest
```

The museum download is optional. Its checksum is verified before bundling. The 3D studio uses an original Doric portico when the scan cannot be loaded. To run the device suite, boot an isolated emulator and run `bash tools/test_emulator.sh`. The suite clears ARETĒ data on that test device.

GitHub Actions builds the debug APK and runs the emulator suite. A successful run publishes `arete-native-debug` and `arete-emulator-results`. The compiled-only artifact can also appear when device verification fails.

## Installation and backups

Android requires updates to use the same signing certificate as the installed app. Debug signing keys can differ between computers and GitHub runners. Use Settings → Export tracking backup before replacing an installation signed with a different key. A tracking backup preserves habits, tasks, goals, lessons and journal entries. Keep original EPUB and STL files for re-import. Preserve a stable private signing key for future installs and updates.

Open Settings → Notification permissions to enable alerts, then set a habit, task or evening reminder. Android schedules these alerts inexactly. Device power settings can delay delivery, and force-stopping the app may suspend alerts until it opens again.

## Current scope

The EPUB reader supports DRM-free EPUB 2/3 text, chapter navigation, adjustable font size and saved reading position. Covers, full-fidelity page layout, highlights, notes and search are future work. Import limits are 20 MB compressed, 48 MB expanded and 3 million extracted characters. Source-text links open the browser and identify editions where available.

The current curriculum contains nine lessons and the habit history covers seven and 28 days. Recurring tasks, subtasks, calendar integration, an expanded curriculum, and more bundled sculptures are future work.

Code and original graphics are MIT-licensed. Third-party assets and source texts retain their own terms. See [asset credits](DESIGN.md).
