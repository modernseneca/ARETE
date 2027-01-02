
# Verification

## Aretē 0.21.0

- The Android 16 test device accepted an upgrade from the previous GitHub APK. Both APK signatures verified with the same certificate. The installed 0.21.0 package matched the tested file by SHA-256.
- On a new profile the first dashboard check stopped at Welcome. After going through Start, name and Continue on this device, TodayChecks passed at 822 × 1840, density 328, with animations on. It exercised a repeated reschedule, reviewing a time without saving it, opening memory, Skip today, silent Daily brief, recent history, navigation and both themes.
- The editor test left a new task using Back, resumed it in Add with its 20-minute interval, saved the reminder, checked the scheduled time, then used Undo and verified the task remained. The completion check covered the full-day message, Undo, a habit check-in and the empty Important section.
- 30 Aura memory logic checks passed. Separate isolated Android checks covered persistence, pausing, clear, expiry, undo and draft recovery. Core, planning, Aura command, 35 insight checks and the calendar Worker tests passed.
- NativeChecks with the widget host passed. The timed alert arrived 1,016 ms after its target on this emulator. Repeat and snooze passed. Android lint reported zero errors and 127 warnings.
- These runs used synthetic data. They do not verify a physical Samsung device, live account sign-in, a real linked calendar, live Health Connect data, hosted voice playback or notification delivery on other devices.

## Aretē 0.20.1

- The Android 16 emulator accepted an update from 0.20.0. The final package also opened Welcome after a clean installation. The installed checksum matched the local test APK. Both installers used the same test certificate.
- TodayChecks passed with animations enabled at 822 × 1840 and density 328. It covered silent open, explicit Listen to Aura, Pause and Resume, a previous day, light and dark appearance, rapid tab switches, Done, Undo and habit check-in. A preview also passed at 320 dp with font scale 1.25.
- Synthetic Health Connect records covered eight dates. The first two test attempts returned no readings. A normal open and repeat runs, including the final APK, showed 7h 42m and 6,432 steps, a difference of 1,112 steps over the previous day at the same time, and previous-week averages of 7h and 5,600 steps. Habits showed 8 of 12 check-ins. The cause of the initial missing readings was not isolated. Unavailable readings do not contribute zeros to the average.
- All 35 AuraInsights checks passed, including past dates, partial histories and time changes. The core, Aura command, planning and Worker tests passed. Android lint reported 0 errors and 130 warnings.
- NativeChecks with the widget host passed, including the Daily brief shortcuts. The timed notification appeared 1,031 ms after its target. Repeat and snooze passed.
- The temporary voice service emitted silence and word positions. These tests do not verify the sound of a device voice, a physical Samsung phone, Samsung Health sync or live hosted suggestions. Neither test service ships in the APK.

## Aretē 0.20.0

- The Android 16 emulator at 822 × 1840, density 328, accepted an update from 0.19.0. Fresh installation of the final test APK opened Welcome. The installed checksum matched the local file, and both versions used the same test certificate.
- The Today checks used sample tasks and habits. Opening a brief, selecting a previous day, navigating quickly, completing a task, undoing it and checking off a habit passed. Earlier preview builds were also inspected at 320 dp and 125% font scale and across morning, afternoon, evening and night.
- A separate test app seeded eight days of synthetic activity in the emulator’s Android Health Connect service. The first automated attempt saw no totals. A normal launch and repeat runs including the final candidate showed 7h 42m of sleep, the seven-night average of 7h, 6,432 steps and an increase of 1,112 over the same time yesterday. The previous date showed 5,320 steps. The test speech service supplied silence and word markers to exercise autoplay, Pause and Resume. Neither test service ships in Aretē.
- All 21 host checks in tests/AuraInsightsChecks.java passed, including Monday boundaries, missing records, time changes and the local coaching rules. The local planner, Aura command and Worker checks also passed. Android lint reported 0 errors and 130 warnings, including programmatic view constructors and existing compatibility and localization findings.
- NativeChecks with widgetHost enabled passed, including the two new Daily brief shortcuts, the dedicated review and call controls. The reminder posted 1,019 ms after its target on this emulator. Repeat and snooze passed.
- Live account coaching, real speech quality, actual Samsung Health records and Galaxy launcher behaviour were not tested. Monday analysis was checked with test dates.

## Aretē 0.19.0

- A disposable Android 16 emulator at 822 × 1840 and density 328 accepted an in-place update from 0.18.0. Both APKs use the same test certificate. The installed file matched the local APK by SHA-256.
- The widget host bound nine providers. Android rendered 90 samples across light, dark, compact, regular, tall and 350 × 222 dp sizes. The nine default light renders match the picker resources.
- The host checked top alignment with one task, insertion order with two, completion and undo, repeat restoration, both strip lengths, all seven date buttons, resizing, habit checks, calendar paging, the event editor, health visibility controls and the weather switch.
- A test opened all nine configuration screens and checked the in-app shortcuts. Saving a seven-day strip with adjusted opacity changed the visible widget. Hiding the calendar background, selecting linked calendars and setting 30 days left the strip unchanged. Cancel discarded unsaved changes on the other copies.
- The microphone and orb entered the call screen. The message sheet opened and closed, and the handset ended the call. Day ahead, Aura brief and Daily review opened the review. The test image had no working speech service.
- The reminder, repeat, snooze, planner, Aura command and local Worker suites passed. Lint reported 0 errors and 124 warnings, including version-specific widget attributes, localization and layout suggestions.
- The tests used sample data. Samsung One UI long-press menus and sizing, microphone input, spoken playback, live weather and personal calendar or health data still need a device check.

## Aretē 0.18.0

- The signed GitHub test APK was installed over 0.17.0 on a disposable Android 16 emulator. Both versions use the same package and signing certificate.
- Android registered and bound eight launcher providers. The test rendered 80 samples across light and dark modes, narrow and tall sizes, fixture and live layouts, and a 350 × 222 dp slot approximating the reported Galaxy proportions.
- An Android widget host resized Day ahead to one, three and five rows, tapped all seven weekdays, returned to today, completed a task and used Undo in compact and expanded layouts. The tests covered duplicate and stale actions, the next task, and restoring the reminder schedule.
- Android opened the task editor with the selected day from Day ahead and today's date from One thing at a time. An empty date opened the event editor. The tests also opened the calendar, task list, item details, habit list, city chooser, health settings, dictation sheet, three Call Aura shortcuts and the separate spoken review.
- Habit switching, logging and Undo, health visibility toggles, daylight and hourly switching, summary cycling, timed delivery, repeat and snooze passed. The planner, Aura command, host and Worker tests passed. Android lint reported 0 errors and 117 warnings, including newer Android XML attributes and layout performance suggestions.
- Health and weather checks used synthetic inputs. The emulator checks verify navigation to the speaking and listening screens. Physical One UI sizing, microphone input, online audio, live forecasts and a personal Health Connect feed still need real-device testing.

## Aretē 0.17.0

The eight new Android widgets replace all eight original launcher providers. On an isolated Android 16 emulator, the installed package advertised exactly eight providers. An Android AppWidgetHost bound each one and received its RemoteViews. Tests selected an appointment and returned to today, completed and reopened a recurring task, switched and checked a habit, undid the check-in, toggled hourly weather, hid and revealed both health panels and cycled through the three summaries. The task undo restored the original repeat anchor.

A separate launcher check pinned A voice shortcut and Afterglow to the emulator home screen. Tapping the orb opened an Aura call. The microphone opened the quick planner and the play control opened the current afternoon review. The test image had no speech service, so these checks exercised the typing and transcript fallbacks. Android also rendered each widget at regular and compact sizes in both themes. The regular samples form the picker previews.

Weather and health checks used synthetic inputs including missing temperatures, clock changes, stale observations and revoked access. No real Health Connect records were used. Physical Samsung launcher sizing, live weather service availability, Google login, microphone capture and online Aura playback still require a phone check. Debug, Android test and release bundle builds passed. Lint reported zero errors and 112 warnings. The APK signing certificate matches 0.16.0.

To repeat the optional binding check on a disposable emulator, allow the test package to bind widgets with `adb shell appwidget grantbind --package org.arete.discipline --user 0`, run `adb shell am instrument -w -r -e widgetHost true org.arete.discipline.test/org.arete.discipline.NativeChecks` and revoke the temporary permission with `adb shell appwidget revokebind --package org.arete.discipline --user 0`. Use the same app and test build and grant notifications first. The test resets planner data.

## Aretē 0.16.0

The GitHub APK targets Android 16 and accepts Android 8.0 and later. Its signing certificate matches 0.15.0. These checks used an isolated Android 16 emulator and synthetic entries.

- **Update and storage.** Created a task on the 0.15.0 APK, installed 0.16.0 over it and found the same task. Swiping it into Important updated both Plan sections.
- **Fresh installation.** The automated UI run passed the welcome and guest setup, item creation menu, section expansion, week and month calendar, day brief and a new habit. In the previous Aretē experience it checked a habit, confirmed its state after relaunch, saved a task, completed a lesson and opened Mind.
- **Appearance and navigation.** Checked a profile name change, Settings shortcuts, Free and Aretē+, About, theme changes and voice selection. Switching the emulator between Cape Verde, Nairobi and Tokyo showed morning, afternoon and evening reviews. Read review and Carry forward listed the expected unfinished task.
- **Alarms.** The Android test received a real notification 1.023 seconds after its target in one run. It checked the next 20-minute interval, used the notification's ten-minute snooze action, rejected stale actions and cancelled the repeat on completion. The 20-second settings test opened a full-screen alert with the display off.
- **Boundary tests.** Checked minute intervals, daylight-saving rollback, midnight delivery, clock and zone changes, a 301-entry queue, habit archive dates, stale edits and restoring the repeat anchor on Undo. Calculated intervals do not measure a physical phone's idle-mode delivery.
- **Build.** Debug and Android test builds, host logic, planning, Aura commands, source syntax, XML, content checks and seven local Worker tests passed. Android lint reported zero errors and 120 warnings, including text localization, XML attributes, custom view constructors and touch accessibility.

### Checks still needed on a phone

Use a test account and a backed-up installation. Check login and account recovery, live calendar and Samsung Health permissions, online Aura planning, spoken voices, microphone interruption, notification sound and vibration, locked-screen behavior, battery restrictions and delivery after reboot. The emulator had no installed English speech voice. It showed the transcript and voice installation options. These results do not certify a Google Play update or physical Samsung behavior.

For a reminder test, check **You → Settings → Alerts and alarms** and allow notifications. Try **Test alert in 20 seconds**, lock the display, then try a recurring task. Check both the next repeat and cancellation. Android controls when the full-screen activity or a banner is shown. See [Android alarm scheduling](https://developer.android.com/develop/background-work/services/alarms) and [time-sensitive notifications](https://developer.android.com/develop/ui/views/notifications/time-sensitive).

Use only a disposable emulator for `tools/test_emulator.sh`. It resets test data and requires working notifications and exact alarms. The script fails if the timed test is skipped.

## Aretē 0.15.0

An Android 16 emulator retained two test tasks and went straight to Today during an upgrade from the GitHub 0.14.0 APK. A separate clean install displayed the welcome, first-name and account pages. The final APK played the bundled introduction through to completion. Stop, Listen and Replay all changed the playback state as expected. The recording was also checked separately by ear.

The UI regression checks covered Today, Plan, You, calendar, habits, tasks, lessons and local persistence during development. Native checks, host logic, planning snapshots, Aura commands and both Worker test files passed. Final Android lint reported 0 errors and 119 warnings. The signing certificate matched the previous GitHub APK.

This emulator has no Google Play services. It showed the missing-account fallback. Live Google and email authentication, physical Samsung phones and upgrades over Google Play installations were not tested.

## ARETĒ 0.14.0

Android 16 emulator checks covered an upgrade from the 0.13.0 GitHub APK with a saved task, expanding and collapsing Plan, marking an item important, the seven-day activity view, habit creation, a meeting, day and night appearance, and centered menus at two screen sizes. Both Today buttons opened the Aura call screen. This emulator had no installed speech voice, so spoken playback and microphone interruption need a separate device check.

Native instrumentation, host logic, planning snapshots, Aura command tests and both Worker test files passed. Android Lint reported 0 errors and 120 warnings. The APK signature verified with the same certificate as the 0.13.0 GitHub release. Physical Samsung devices and an update over a Google Play install were not tested.

## ARETĒ 0.13.0

The Android 16 emulator passed native instrumentation. Checks covered local onboarding, morning, afternoon and evening layouts, task completion and undo, a saved first task across restart, and turning the daily reminder on and off. A simulated reminder delivery posted a private notification. On-device timing with the phone asleep still needs a hardware check.

With the microphone denied, Aura accepted typed commands. A conflicting move left the task unchanged. A follow-up time produced a proposal and the new time was saved only after confirmation. A separate test handed a new task back to Plan. Live interruption, hosted narration and physical Samsung behavior still need testing.

The core logic, daily planning and Aura command tests passed. Android Lint reported 116 warnings and no errors. The GitHub APK uses the same signing certificate as the 0.11.9 GitHub APK. Android may reject an update over an installation signed by Google Play.

## ARETĒ 0.12.0

The Android 16 emulator completed the native checks. A disposable Firebase email account verified the cancel and confirm paths for account deletion. Firebase refused sign-in after deletion, the local account avatar and session were removed, and an unrelated local avatar and planner task were preserved. The bundled Privacy Policy opened with network access disabled.

A local payload check verified that Health Connect totals did not change the online request and remained available to Phone voice in each review period. The Worker tests passed, including handling of requests from earlier builds. The public Privacy Policy and account-deletion page were reachable without sign-in. The dedicated Google Play reviewer account successfully signed in using email and password.

## ARETĒ 0.11.9

Verified both membership pages, the Plus availability message, and Android Back on the Android 15 emulator. The Free and Plus navigation also passed on Android 16. Evening Review matched Day, Night, and Automatic on Android 15, including the themed voice picker. The Android 16 test image showed faint light-mode system navigation buttons in both ARETĒ and Android's own Settings.

Android 16 native instrumentation checked the high-importance channels, Android's default notification tone, and preservation of muted legacy channels. The Android 15 emulator posted a scheduled 20-second test to the timed priority channel while locked. Sound and notification order on a physical Samsung phone were outside this check.

## ARETĒ 0.11.8

The signed debug APK and unsigned release bundle built with Android SDK 36. The debug APK uses the same signing certificate as 0.11.7 and its SHA-256 matches the updated APK on the Android 15 emulator. Android lint had no errors and reported 110 warnings. Host logic checks, native instrumentation on Android 15 and 16, the Android 16 UI smoke test, and local Worker tests passed.

The membership sheet opened in Day and Night and was usable with a narrow display and enlarged text. Android Back dismissed it. Evening review opened while signed out and narrated with the phone voice on Android 15. Android 16 displayed the transcript with no phone voice available on that emulator. A signed-in hosted voice session and a physical Samsung phone were outside this verification.

## ARETĒ 0.11.7

The signed APK installed in place on the Android 15 emulator and preserved saved preferences. The installed APK matched the final local build, and native instrumentation passed.

The About screen opened from Settings in both palettes, displayed the new artwork, version, project links and installed-certificate row, and returned to Settings with Back. The logo was checked visually and its foreground was present in both day and night screenshots. The MIT License and Terms opened offline. Their bundled files matched the canonical repository texts. The local calendar and review Worker tests passed.

## ARETĒ 0.11.6

The signed Windows build installed over 0.11.5 on the dedicated Android 15 emulator and preserved the saved task and reminder preferences. Installed and delivered APK checksums matched. Native instrumentation passed. The build also passed offline using the cache under the local ARETE Tools folder.

### Alerts

Android granted the calendar exact-alarm permission with legacy special access set to its default. Denied notifications were detected by Alerts, and the test became available after notification permission was granted. The 20-second test used the same alarm category as tasks, woke the locked emulator, and left a notification record. The 10- and 20-minute settings queued their correct following occurrences. Two one-minute alerts fired consecutively on the locked emulator. Stop repeating and Mark done both ended their series. The original settings and app data were restored. The physical Samsung device was outside this verification.

### Voices

The same sentence produced distinct audio for Helios, Draco, Pandora and Phone with the emulator's installed voices and with one installed voice available. The picker applied each choice, and a simulated hosted failure kept the selected phone style. The local Worker routing tests passed. Cloudflare's 10,000-Neuron daily allowance was exceeded during testing, so hosted playback was unavailable for a live check.

## ARETĒ 0.11.5

### Repeating reminders

The isolated Android 15 emulator was used to exercise task alerts with notification, exact-alarm and full-screen access enabled. The 20-minute lock-screen alert scheduled its next occurrence and **Stop repeating** ended the series while leaving the task open. The 10-minute alert scheduled its next occurrence and **Mark done** completed the task and ended the series. Two actual alarms fired on a one-minute cadence while the device was locked. Scheduled alerts survived restarting ARETĒ.

### Dictation

An instrumented Android speech-recognition result injected the full mechanic Leo request. It opened one editable draft with the 20-minute reminder selected. Cancel left the task list intact. One tap on Add saved one task and its alarm. The test also set a manual 10-minute reminder. The fixture exercised the same callback that accepts a recognized utterance. Audio transcription by a physical phone was outside this check.

### Spoken review

Morning, afternoon and evening all entered the speaking state from Home without touching the ring. The test exercised stopping playback, opening Voice options, cancelling a choice and applying the phone voice. An Android instrumentation check confirmed all four voice choices and verified that a cloud failure automatically started phone narration. The production Cloudflare account reported 10.2k usage against its 10k daily allocation, and the live voice and planner endpoints returned 502. Hosted narration and cleanup await a fresh allocation for live verification. The Worker passed its local automated tests.

## ARETĒ 0.11.4

The signed APK matched the installed build on the dedicated Android 15 emulator. Installation preserved saved preferences and native instrumentation passed.

All eight native widget providers bound and applied their views in an Android AppWidgetHost outside ARETĒ. The test kept New Plan on the in-app dashboard and verified the removal of the prior overview cards. Live city search selected London. Both weather layouts displayed its temperature and humidity, and Weather Brief showed the feels-like temperature. Tapping Weather opened city settings. The Golden hour window, explicit travel route, and Daily progress totals appeared with the expected data in the widget host. Temporary widgets and app fixtures were removed.

Steps and Sleep clock rendered temporary Health Connect records in the widget host. The synthetic totals were 2,311 steps, 7 hours 11 minutes of sleep and a 17-minute workout. The test removed those records, restored app permissions and restored emulator preferences.

The deployed Worker returned distinct audio for Helios, Draco and Pandora to a verified account. Signed-out and unverified requests, unknown voices, and unsupported fields were rejected. The 0.11.4 voice test completed a live Helios review, changed to Pandora and stopped it in the app. The emulator preferences and temporary account were cleaned up. The final widget-layout addition preserved the tested review code.

## ARETĒ 0.11.3

The Android 15 emulator installed the signed APK over 0.11.2. The installed package matched the delivered file and the upgrade preserved saved preferences byte-for-byte. Native instrumentation passed.

The themed date sheet passed month navigation, selected-date accessibility, Cancel, Use date, and Today checks. The final APK updated the date in the Event draft and left Home's date unchanged. The in-app microphone sheet requested microphone access, started listening, and passed the typed fallback and cancellation checks.

The redesigned Next event and Habits cards opened the selected event and Habits section. Sleep and Movement handled missing data in both Day and Night. With temporary Health Connect records they showed 7 hours 11 minutes of sleep, 2,311 steps and 17 minutes of exercise. Tests removed the records and restored health permissions.

Changing the emulator's local zone exercised Morning, Afternoon, and Evening from Home. All three played with the on-device voice. The Evening review also passed Stop and Carry forward selection, cancellation, and confirmation. The original time zone and data were restored.

The deployed Cloudflare Worker denied signed-out and unverified requests and rejected non-statistical fields. A verified disposable account received a complete British-voice MP3 for morning, afternoon, and evening, with no-store response headers. On the delivered APK, a verified test account opted in and played the complete Afternoon review through Cloudflare, then replayed and stopped it. The ring was inspected during playback. Temporary Firebase accounts were removed. The final playback test restored its emulator preference snapshot. An earlier emulator shutdown interrupted restoration of an earlier test profile.

## ARETĒ 0.11.2

The signed personal APK installed over 0.11.1 on the Android 15 emulator, matched the installed package checksum, and preserved existing preferences byte-for-byte. Native instrumentation passed.

The full-screen amber ring was checked at rest and during narration. Playback stopped from the ring, when opening Carry forward, and when leaving the screen. Carry forward moved only the selected task after confirmation. The listening control and Carry forward remained accessible at 320 dp with larger text and reduced motion.

The two supplied recordings matched the WAV files packaged in the APK. Playback instrumentation observed the opening cue, dynamic Android speech and closing cue in order, then verified that stopping during the opening cue cancelled the rest of the review.

## ARETĒ 0.11.1

The signed build installed over 0.11.0 on the Android 15 emulator with saved preferences preserved byte-for-byte. The APK checksum matched the installed package and native instrumentation passed. The full-screen review opened as its own screen, with a centered, accessible playback circle and a separate Carry forward action.

Android playback reached completion, replayed, and stopped from the circle. Opening Carry forward stopped playback. Cancelling a move preserved the task, and confirmation moved only the selected task and refreshed the player. Android Back and Close returned to Home. A 320 dp layout with 1.5× text and reduced motion kept its controls visible. The tests restored the original emulator preferences and display settings.

## ARETĒ 0.11.0

The signed APK installed over 0.10.1 on the Android 15 emulator, matched the installed APK checksum, and preserved the tracking and reminder preferences byte-for-byte. Native instrumentation passed after its calendar fixture added free and busy availability values.

A physical tap on the Home briefing opened a free-time proposal. Cancelling left the task unchanged. Confirming scheduled the highest-priority unplanned task after a busy event. A task detail move and a reviewed voice transcript moved the same task and preserved its notes and priority. The planning helper also passed host checks for overlaps, configured hours, all-day entries, cross-midnight intervals and daylight-saving transitions.

The Next event widget opened the displayed event. The evening review completed through the installed on-device speech engine and supported replay and stop. Selecting one unfinished task and confirming moved only that task to tomorrow, preserved its notes and priority, and removed its old time and reminder. A disposable verified account brought a live Cloudflare-selected delivery style into the audible review. The account was removed afterward. The spoken wording keeps task and habit titles on the phone. Voice character and Samsung-specific behavior depend on the voice and device in use.

Two real timed task alerts appeared over the lock screen. Snooze queued a ten-minute reminder and left the original task schedule unchanged. Mark done recorded the completion date and cleared only that task's alarm. An Android Calendar Provider update queued both linked start and end alarms while ARETĒ was in the background. The linked start appeared over the lock screen at the provider's scheduled time. The harness removed the test calendar and restored the original emulator preferences and permissions.

## ARETĒ 0.10.1

The signed APK installed over 0.10.0 on the Android 15 emulator and preserved the saved tracking preferences byte-for-byte. The installed APK matched the delivered file, and native instrumentation passed.

The Home test cancelled deletion, then confirmed it for an active habit and for a habit already in Archived habits. It checked that deletion removed the selected habit, its check-ins and reminder, while preserving the unrelated habit, task and journal records. The previous ARETĒ Practice editor also deleted a habit while preserving the other one. The test scrolled through all six Home sections, opened ARETĒ AI beside Meetings, and reviewed a local draft without leaving Home or saving the draft. The translucent section buttons were visually checked in Day and Night. The tests restored the original emulator preferences.

## ARETĒ 0.10.0

The signed APK installed in place on the Android 15 emulator, matched the installed package checksum, and preserved the saved tracking preferences byte-for-byte. Native instrumentation, 14 host logic checks and Java syntax parsing passed. Delivery SHA-256 `e3f53ffdd7e93dc48d20b83309338278998d44f29e410a710e425e8aa4e264ce`.

Dashboard checks on Android 15 exercised tapping the three day-summary counts, swiping between Home sections, opening Calendar inline, navigating weeks and months, Today, and searching. A synthetic event in the Android Calendar Provider verified all-day labels and marking and unmarking a linked occurrence as Important. Saved high-priority tasks still appear in Important, and an empty count badge is hidden. Habits could be edited, checked in and archived separately from To-do.

The retained Today, Practice, Tasks, Academy and Mind screens ran on the delivered APK. The core smoke sequence checked a habit, preserved its progress after relaunch, created a task, completed a lesson and opened Mind.

Profile and Settings checks covered the grouped settings, saving a display name, and displaying and removing a local avatar. On the delivered APK, the Android Photo Picker imported a synthetic image and both colors were visible in the Home avatar. A disposable verified Firebase account received and cached a live automatic ARETĒ AI briefing without a manual refresh control. The tests removed their fixtures and restored the emulator preferences. Google photo retrieval on a real user account remains unverified.

A timed local event woke the locked Android 15 emulator and opened the full-screen alert with its event title. While ARETĒ was in the background, a change from the Android Calendar Provider queued both start and end alerts. Both appeared over the lock screen at their configured times on the delivered APK. A focus timer posted an alarm notification with full-screen access disabled. The tests restored the original Android permissions and removed the test calendar. Samsung-specific lock-screen behavior requires a physical-device check.

## ARETĒ 0.9.1

The signed APK installed over 0.9.0 with its stored test state intact, matched the installed checksum, passed native instrumentation, and opened the existing dashboard directly.

A disposable Android 15 user launched the exact APK with no previous app data. A short drag stayed on Welcome. A full drag and a tap reached the first-name screen. Next opened email sign-in, Create account, and Continue with Google choices. Both Back paths retained the name. Continue on this device opened a personalized dashboard and the next launch opened Home directly. Testing removed the secondary user and restored the original emulator profile with its ARETĒ preferences intact.

The account page controls were exercised through the choice of sign-in mode. The onboarding test ended through local continuation. Screenshots and a clip of the reveal are in the Windows 0.9.1 verification folder.


## ARETĒ 0.9.0

The exact signed APK installed over the previous build on Android 15, matched the delivery checksum and preserved saved preferences. Native instrumentation passed. The final appearance suite exercised Day, Night and Automatic, swipe navigation across Home, Calendar, Tasks and AI Planner, the nested week gesture, Plus and checklist persistence after relaunch.

Firebase accepted email signup and verified email sign-in with disposable accounts. The exact APK opened the account screen, rejected an invalid email login through Firebase and launched the Google system provider. Successful Google sign-in with an enrolled Google account remains unverified.

The deployed ARETĒ Cloudflare Worker rejected unsigned, invalid-signature and unverified-account requests. Through a real verified Firebase session, the live model returned the requested timed event draft and an allowed briefing tone. The test removed all disposable accounts it created.

In a separate end-to-end test, the exact signed APK logged in with a verified Firebase email account, sent a request to the deployed Worker, and opened the returned event in its review editor. The test removed the disposable account and restored the original preferences byte-for-byte.

## ARETĒ 0.8.1

The signed 0.8.1 APK installed over 0.8.0 on the Android 15 emulator and preserved the saved test preferences byte-for-byte. The installed package matched the delivery checksum. Native instrumentation passed.

The dashboard check covered the named greeting, the compact health labels, the Important, To-do and Calendar filter order, and completing and reopening New Plan items. The Calendar preview check covered the event title, schedule, notes, reminder, edit control and return to the day.

The task preview showed the saved date, notes and reminder action, and closed back to Important. Android consent and the compact health row were checked with synthetic Health Connect records. The screen displayed 2,311 steps, 7h 11m of sleep and 17 minutes of exercise. The fixture removed its records, and the test restored the original permissions.

## ARETĒ 0.8.0

The signed APK installed over 0.7.0 and preserved the existing test preferences. The final Android 15 app passed native Calendar Provider instrumentation with synthetic records, including recurrence and all-day events, read-permission denial, and native calendar intent payloads. The UI suite passed for the daily dashboard, add and edit, Important and To-do, new habits and check-ins, calendar navigation, and local planner draft review.

With Android consent, the final build read 2,311 steps, 7h 11m of sleep, and 17 minutes of exercise from separately installed synthetic Health Connect records. The test removed its records and restored ARETĒ’s original permission state. The emulator resolved Android’s speech and Clock intents to installed handlers. The retained ARETĒ habits, tasks, lessons and Mind regression also passed.

## ARETĒ 0.7.0

The Android 15 emulator accepted the signed 0.7.0 upgrade from 0.6.3 with saved test preferences intact. The final APK matched the on-device checksum. Native checks covered timed task metadata, event storage, full calendar backup restore, and importing a previous-format backup without losing calendar events.

On Android, week and month paging, date selection, day briefing, task and timed-event editing, completion and reopening, and local draft review passed. The final build also passed the retained habit, task, lesson, and Mind smoke suite reached through the new Settings screen. The Cloudflare Worker passed local tests with mock inference. Deployment and a real inference request require an authenticated Cloudflare account.

## ARETĒ 0.6.3

The signed upgrade preserved saved preferences on the Android 15 emulator. The final APK matched the installed package checksum and passed native instrumentation and the core UI smoke suite.

Status-bar checks compared the previous build with the morning and night themes in 0.6.3. The edge color step fell from 23 channel values to at most 2 around the former boundary. The dock, swipes in both directions and 3D gestures were checked again. Native tests covered the archive-date boundary and a backup containing 501 journal entries and tasks.

Targeted Android workflow checks covered nested Back, the fifth habit, clearing optional goal dates, EPUB Reader return paths and confirmation for removing an imported model. On the final build, the Marcus Aurelius profile also retained Reading after Back from the 3D studio. The final build only changed Rhythm chart styling after those workflow checks.

## ARETĒ 0.6.2

On the Windows Android 15 emulator, the installed package matched the signed APK checksum and retained the existing test preferences during an in-place upgrade. Native instrumentation and the existing habit, task, lesson and Mind smoke suite passed.

The motion check moved between all four main destinations in both directions and confirmed that short and edge gestures do not change pages. It also checked vertical scrolling and the bundled 3D model’s drag interaction. The plus panel’s entrance was captured in motion. The five action tiles and close button were reachable on a 320 dp screen with 1.5× text and Android animations switched off.

## ARETĒ 0.6.1

The app and instrumentation APKs compiled. The signed build installed over the local 0.6.0 build on the Windows Android 15 emulator. The emulator retained the previous app-state file byte for byte. Native instrumentation passed for all 14 credited portrait records, their individually matched image resources, and image decoding. It also verified the unavailable portrait case and the existing app data and theme checks.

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
