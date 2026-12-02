# ARETĒ — Aegean Native · 0.5.0

A native, offline-first Android personal discipline and philosophy application. The V1–V4 WebView implementation has been replaced with Android Views, native drawing, Android file pickers, local preferences/files and OpenGL ES. **No HTML, CSS, JavaScript, WebView, account, analytics or Internet permission.** This is an open-source development project, not a verified production release.

## What's in the project

- **Today:** interactive commitment orb, four habit bubbles, daily quotation or labelled modern reflection, week summary, focus timer and due tasks. Fixed-height orbit viewport. Habit updates do not rebuild the orb.
- **Practice:** create/edit/archive daily habits, daily reminders, dated tasks with priority and reminders, numerical goals, seven-day and 28-day progress, streaks and historical check-in correction.
- **Academy:** four philosophers (Marcus Aurelius, Seneca, Epictetus, Aristotle), twenty rotating readings, nine lessons across three levels, exercises and lesson completion. Local text EPUB library and original native OpenGL ES 2.0 sculpture studio.
- **Mind:** five guided reflection exercises, including control audit, balanced thought examination, evening examination, impulse interruption and trading-process review; private journal. Educational, not clinical or investment advice.
- **Data and reminders:** local persistence, JSON tracking backup/restore, native inexact Android notification scheduling, rescheduling on reboot/time changes, optional evening reminder and focus notification. Data is protected by the device/app sandbox, not independently encrypted. Backup files contain sensitive records and should be protected.
- **Design:** light ivory/Aegean/mineral palette, luminous fluid orb, pastel bento tiles, original Aegean architectural landscape, translucent floating pill navigation with sampled backdrop blur on Android 12+ and a softened fallback, and rounded native form sheets. See `DESIGN.md` for how all five references were applied.

## Build a real APK through GitHub (no Android Studio required)

1. Extract this ZIP into an empty local directory. Create an empty GitHub repository (for example `arete`). Keep it private initially if you want to inspect the code before publishing under the MIT licence. Upload **the contents of the extracted project**, including `.github/workflows/android.yml` and all `app`, `tools`, and `tests` directories. Git preserves hidden folders reliably:

   ```bash
   git init -b main
   git add .
   git commit -m "ARETE native Android 0.5.0"
   git remote add origin https://github.com/YOUR-USERNAME/arete.git
   git push -u origin main
   ```

2. In your repository, select **Actions → Native Android APK and emulator tests**. Pushes trigger the workflow; you can also choose **Run workflow**. The repository must allow GitHub Actions. It runs host checks, installs Java 17, Android SDK 35 and Gradle 8.9, builds the native debug app and instrumentation APK, starts an Android API 35 emulator, and runs native instrumentation plus UI checks using adb. The optional museum scan is checksum-verified before packaging if downloaded successfully.
3. After a **successful** run, download `arete-native-debug` from the Artifacts section. Extract `app-debug.apk`, transfer it to the phone and open it to install. Approve installing from that source only if you trust the downloaded build. `arete-emulator-results` contains actual emulator screenshots, instrumentation results and logs when generated. If a job fails, inspect the failure rather than assuming an APK is usable.
4. For reminders, open Areté → Settings → Notification permissions, then edit a habit/task or set an evening reminder. Android's power management may delay notifications. Force-stopping the app can stop reminders until it is reopened.

**Build status:** No APK or emulator screenshot is included in this source archive. The authoring environment lacks the Android SDK, Gradle, adb, emulator and hardware virtualisation; network downloads failed DNS resolution. The Java host tests and syntax-only checks passed, but Android compilation, emulator tests, physical-device testing, the native GL renderer and the blur effect have not been verified on Android. The workflow is supplied for that next verification step.

## Build locally

Requires Android 8.0+ (minSdk 26), OpenGL ES 2.0 support, JDK 17, SDK API 35, Android Gradle Plugin 8.7.3 and Gradle 8.9. Use Android Studio to open the project and choose the installed Gradle 8.9 distribution if prompted. The Gradle wrapper binaries are not bundled. Alternatively:

```bash
bash tools/check_host.sh
gradle :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
# On an isolated emulator only, this script clears the test app's data:
bash tools/test_emulator.sh
```

For long-term use, establish your own stable release signing key. GitHub debug keys can change across runs. If a newly signed APK cannot update an installed build, export your tracking data before uninstalling. Never commit signing keys or credentials. This app uses the earlier package name; native preferences are separate from V4's WebView storage. Export a V4 JSON tracking backup **before upgrading**, then import it through Settings in V5. Books and imported sculptures must be imported again. Do not uninstall an earlier app until its data has been safely exported.

## Project structure

- `MainActivity.java`: native navigation and screen composition, input sheets, native file picker and focus UI.
- `Visuals.java`: colour tokens, gradient surfaces, orb, iconography and original Aegean scene.
- `FrostedDock.java`: downsampled native backdrop sampling and blur; independent fixed bounds.
- `Store.java`, `DailyMath.java`: persisted state, progress, validation, reminders and V4 backup migration.
- `EpubBook.java`: bounded ZIP/EPUB parsing, metadata, safe text-only chapter extraction.
- `MeshData.java`, `SculptureView.java`: native OpenGL geometry, lighting, touch-controlled rotation and binary STL validation.
- `ReminderScheduler.java`, receiver classes: Android local notification scheduling.
- `app/src/main/assets/content.json`: starter philosophy corpus (quotes with attribution; modern reflections distinctly labelled).
- `tests/`, `tools/`, `app/src/androidTest/`: host logic/syntax tests and Android-specific regression tests.

## Genuine sculpture and attribution

The optional original source is the **Bust of Marcus Aurelius Ra 61 b**, Musée Saint-Raymond / IMA Solutions, CC0 1.0: https://commons.wikimedia.org/wiki/File:MSR-Marc_Aur%C3%A8le-Ra61b.stl. The fetch script checks the published SHA-1 and byte count. The scan was not downloaded in the authoring environment; native builds fall back to the original portico if no model is present. The studio can import a binary STL file of up to 30 MB / 600,000 triangles and switch its up-axis. Large meshes may exceed device-specific GPU/memory capabilities; the implementation attempts a portico fallback for GPU allocation errors. Test on the target device. No online assets are fetched at app runtime. The five supplied visual references are not redistributed. See `DESIGN.md`.

The short quotations and their source/translation labels are retained from the earlier curated starter corpus. Modern paraphrases are explicitly labelled. Classical book links (user opens the browser): Marcus Aurelius *Meditations* (Gutenberg #2680), Seneca *Morals of a Happy Life* (#56075), Epictetus *Discourses and Encheiridion* (#10661), Aristotle *Nicomachean Ethics* (#8438). These source texts are identified as public domain in the US; check the applicable copyright laws before redistributing. The original code, native illustration, geometry and summaries use the MIT licence. Public-domain/third-party materials remain under their respective terms.

## Known limitations / next verification

- Native UI, notification delivery, permission flows, Android build, instrumentation and physical device behaviour are not yet verified. The screenshots generated by CI, if successful, are the first actual native visual evidence; the design document is not a substitute for them.
- EPUB is a text-first reader for DRM-free EPUB 2/3: up to 20 MB compressed, 48 MB expanded, 8 MB per entry and 3 million text characters. It does not reproduce image-heavy/fixed-layout books, encrypted/font-obfuscated books, custom fonts, original typography, links, highlights or page-accurate pagination. Reader position is saved by section and text chunk.
- Four starter philosophers and nine lessons; expand the reviewed source corpus for greater philosophical depth. Daily readings repeat after five passages per philosopher.
- Focus timer persists its deadline; missed completion is logged on the next launch. Notifications are inexact. No clinical diagnosis or therapy claims.
- The blur fallback and motion require performance/accessibility review on older phones. The application uses native system text fonts; test large font scales. There is no cross-device sync, calendar integration, or full-fidelity EPUB engine.
