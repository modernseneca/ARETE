<p align="center"><img src=".github/arete-mark.svg" width="92" alt=""></p>

# Aretē

**A day well lived.**

Aretē is a native daily planner for Android 8.0 and newer. Bring your calendar, tasks, habits, and daily reviews together in one place.

[Download the latest APK](https://github.com/modernseneca/ARETE/releases/latest) · [Changelog](CHANGELOG.md) · [Report a problem](https://github.com/modernseneca/ARETE/issues/new/choose)

## Aura memory

If you keep putting off the same task, Aura can offer to find it a place in your day. If you usually check in on a habit after lunch, Aura can ask about it around then. **Aura noticed** appears on Today only when there’s a pattern to explain. Review the proposed time before saving or tap **Check in** after you’ve done the habit. **Skip today** hides routine suggestions until tomorrow.

Open **You → Settings → Aura memory** to see the patterns, pause learning or clear memory. Learning starts on this phone by default and looks back 28 days. It works offline and leaves your schedule unchanged until you act. If you enable **Daily reminder**, your usual notification can mention a suggestion without displaying its details.

## Using Aretē

- **First launch** introduces the name and offers an optional **Hear from Aura** greeting. Replay it in **You → Settings → About Aretē**. Slide or tap Start, enter the name used in the daily greeting, then choose email, Google or Continue on this device.
- **Daily brief** opens silently and shows what Aura is checking. Retry unavailable readings or a failed calendar or planner check from the panel. Read Aura’s note about your day, a short takeaway and tailored advice. The final section covers the seven full days before the selected date. Average sleep and steps use only available readings, with coverage shown separately. Monday includes a recap of the previous week. Tap **Listen to Aura** to hear the note in a local English voice, with Pause, Resume and Replay. Health readings, task titles and habit history stay on the device. With online briefing enabled and configured, Aura can use calendar, task and habit counts to choose a coaching approach.
- **Today** follows the time of day. Pick one priority in the morning, find a free slot in the afternoon, or wrap up in the evening. Tap **Daily brief** to read Aura’s summary or any of the seven dates to revisit a day. Tap **Call Aura** for a conversation. **Your day** follows the clock and shows upcoming events and gaps in your schedule. Use Done to finish a task and Undo to restore it, including its repeat interval. In the evening you can move unfinished work and choose a first task for tomorrow.
- **Call Aura** starts the current briefing. With microphone permission and supported on-device recognition, say “Wait” or “Aura” to interrupt. You can also tap **Interrupt**, **Talk** or **Type**. Try “Move that to tomorrow at 9 AM”. Review the new time, then tap or say **Confirm move**. Cancel leaves the item unchanged. Ask for **Resume** to continue a briefing or **Replay** to start over. Spoken follow-ups require an installed English phone voice.
- **Plan** has six expandable rows with a preview of each section. Tap Important, To-do, Calendar, Habits, Meetings or Aura. In To-do, Meetings or Important, swipe right on a local entry to change its importance, or open the entry and tap the same action. Tap the date to change days or search for a task, event or habit.
- **You** shows your last seven days. Tap a day to see what you finished or tap Review to see the full week. Open **You → Settings** for quick controls for Appearance and Daily reminder, or scroll to your scheduling, connection, voice and account options. The daily reminder is optional and Android may delay it.
- **Appearance** offers Automatic, Day and Night in Settings. Automatic uses the phone’s local time. Swipe between the main pages. Aretē respects Android and in-app motion preferences.
- **Accounts** supports email and Google sign-in through Firebase, with email verification and password recovery. Read the privacy policy and terms from the sign-in screen. Calendar access is a separate choice. Delete your Aretē sign-in from **Settings → Profile → Manage account**. Device tasks and habits are stored on the phone.
- **Connections** links calendars already syncing through Android, including a device Google account selected by the user. Health Connect on Android 14 or later supplies consented steps, sleep, and workout time. Samsung Health can contribute when its sharing is enabled. Local reminders use Aretē alerts, and timed items can open the phone’s Clock alarm form.
- **Voice** opens the microphone, then turns the transcript into an editable draft. When Aura is connected, it polishes the wording automatically. Tap **Add task** or **Add event** to save. Try “Remind me every 20 minutes to call Leo.”
- **Drafts** let you finish a new task, event or meeting later. Enter a title or notes and press Back or leave the app. Reopen **Add** to resume within seven days. **Cancel** discards the draft. Drafts set no alerts and clear when you sign in or out.
- **Alerts** can notify at a timed task or event start and when a focus timer ends. On a task, choose **Repeat reminder** to set a preset or custom minute interval. After saving a reminder, check the next alert time or any warning about blocked or delayed alerts. Tap **View reminder** to inspect it. A repeating alert offers **Stop repeating** and **Mark done**. Android may ask you to unlock a securely locked phone to make a change.
- **Free time** under **Plan → Calendar → Show day brief** proposes one open task that fits around busy calendar entries. Review it before saving. Task details also offer **Move to next free slot**. Set your usual planning hours in **Settings → Planning hours**.
- **Calendar** opens within Plan and includes a swipeable week, expandable month, search, and a daily agenda. The Aretē date picker offers Today, month navigation, and a jump to year. Pull down on the agenda handle or tap Show day brief to see your day at a glance.
- **Tasks** supports local tasks, due dates, edits and completion. When you finish a task or check in on a habit, you can tap **Undo** in the confirmation. The calendar supports timed and untimed events. Existing Aretē tasks appear automatically.
- **Habits** lets you create, edit, archive or delete a habit. Set or clear a daily alert in the habit editor. Archiving keeps check-ins. Deleting removes check-ins and scheduled reminders.
- **Home-screen widgets** open under **You → Settings → Home-screen widgets**. Tap a name to request placement on supported launchers, or long-press an empty spot on your home screen and choose Widgets → Aretē. Nine widgets are available. Long-press a placed widget to resize it or choose **Settings**. You can also customize individual copies from the app’s Home-screen widgets page. Each has a live sample preview, a background switch, an opacity slider, four appearance modes and five tint choices. Save applies your choices to that copy. Cancel discards them.
- **Spoken review** starts when opened. Morning covers the agenda, afternoon checks progress and remaining events, and evening recaps completions. Tap the glowing ring to stop or replay. Choose **Phone voice** to hear available sleep, step and workout totals locally through an installed offline speech voice. A verified account can enable online narration with Helios, Draco or Pandora. It uses the part of day, a wording variation, meeting, task and habit counts, plus the next timed event's time if available. Health Connect totals and event titles stay on your phone. When online narration is unavailable, the selected voice falls back to its phone style. In the evening, **Carry forward** moves selected unfinished tasks to tomorrow and clears their time and reminder.
- **Aura** can draft an item locally or use the Aretē Cloudflare Worker when you sign in with a verified Aretē account. Cloud planning sends your typed request or transcribed dictation with the selected date and time zone. When automatic briefing is enabled and AI is connected, a separate request uses the meeting, open task and remaining habit counts, the date, time zone and previous wording style if available. Switch it off in **You → Settings → Aura settings**. [Cloudflare Worker](cloudflare/README.md)

## On your home screen

| Widget | What to tap |
| --- | --- |
| Day ahead | Pick one of five dates centered on today, or enable seven in Widget settings. Resize to see one, three or five entries. Check tasks, open details, call Aura, add a task on the selected date or press the round button for your current brief. |
| One thing at a time | Tasks start at the top, in the order you added them. Tap a circle to complete, Undo to restore, or a title for details. The page counter reveals more tasks. |
| Habit tracker | Tap any habit to check it off or undo. Seven dots show recent days when space allows. Resize to see more habits or tap the page counter for overflow. |
| Call Aura | Both the orb and microphone open the call. Use the keyboard for text, the middle control to talk or interrupt, and the red handset to end the call. |
| Daily review | Tap Play to hear the current morning, afternoon or evening review. In the evening you can choose tasks to carry forward. |
| Aura brief | Tap the compact shortcut to open Daily brief in Today. Expand it into a tile for the title and an optional task summary. |
| Before sunset | Choose a city to follow the sun and moon as Android refreshes the widget. Tap the sky to switch to an hourly forecast, or the city to change it. |
| Rest and movement | Reveal or hide sleep and steps separately. Open Aretē to refresh permitted Health Connect totals. |
| Calendar agenda | Tap a date to open its calendar, a local event for details or the plus button to create an event. Arrows page through events. Pick all, local or linked calendars and 7, 14 or 30 days in Widget settings. |

Day ahead, One thing at a time and Calendar agenda wrap longer titles when space allows. Tap a local item for its full details.

Calendar agenda replaces Just enough in its existing slot. Enlarge an old one-row copy to see the list. If your launcher keeps the old size, remove that widget and add Calendar agenda again.

Home-screen details can be seen by anyone with access to the launcher. Rest and movement hides both totals initially. Weather uses the selected city, with forecasts from [Open-Meteo](https://open-meteo.com/en/docs) and [NOAA solar calculations](https://gml.noaa.gov/grad/solcalc/solareqns.PDF). Data may lag while Android throttles background updates.

## About and support

Open **Settings → About Aretē** in the app for its version, GitHub links, and offline legal notices. Use the issue chooser for bug reports, feature requests, and help. Send suspected vulnerabilities through [private reporting](SECURITY.md).

Read the [MIT License](LICENSE), [Terms of use](TERMS.md), [Privacy Policy](https://modernseneca.github.io/ARETE/privacy/), [account deletion instructions](https://modernseneca.github.io/ARETE/delete-account/), and [asset credits](DESIGN.md#asset-credits).

## Previous Aretē

Open **Settings → More → Open previous Aretē** for the original discipline and philosophy tools and existing data.

- **Today** is a customizable board for habit check-ins, Focus, Rhythm, daily reflection, plans, commitments and tasks. Customize Today lets you hide, reorder or restore the default widgets. The greeting, clock and appearance follow the device time zone.
- **Practice** supports custom daily habits, reminders, dated tasks, goals, check-in history and streaks. Trading habits track following a plan and other behaviour.
- **Academy** includes full-page profiles for 15 philosophical guides with documented portraits where available, nine lessons, a private EPUB bookshelf and a touch-controlled 3D sculpture studio. Guide reflections and direct quotations carry source labels. For thinkers whose works are lost, profiles identify the surviving testimony.
- **Mind** includes five guided reflection exercises and a private journal. The exercises are educational.
- **Settings** includes reduced motion, battery saver, notification controls and local tracking backup and restore. Tracking and journals use app-private storage. Exported JSON contains personal information and should be kept private.

Swipe left and right across Today, Practice, Academy and Mind. The floating dock still opens destinations directly. Its plus button opens shortcuts for a private reflection, habit, task, goal or EPUB import.

See [the changelog](CHANGELOG.md), [design and asset credits](DESIGN.md) and [verification report](TESTING.md).

## Build

The local Windows project can build offline with **Tools/Build-ARETE.ps1** from the ARETE folder.

Use JDK 17, Gradle 8.11.1, Android Gradle Plugin 8.10.1, Android SDK 36 and Android Build Tools 35.0.0. Set `ANDROID_HOME` to your Android SDK and put its platform-tools on your path. Open the project in Android Studio or build with the command line.

```sh
bash tools/check_host.sh
python3 tools/fetch_museum_scan.py
gradle --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest
```

The museum download is optional. Its checksum is verified before bundling. The 3D studio uses an original Doric portico when the scan cannot be loaded. To run the device suite, boot an isolated emulator and run `bash tools/test_emulator.sh`. The suite clears Aretē data on that test device.

Source builds run in guest mode by default. To configure Firebase sign-in or the hosted planner for your own build, copy [the Android service configuration example](docs/arete-cloud.example.xml) to `app/src/main/res/values/arete_cloud.xml` and enter your project values. Git ignores that local file. The published Aretē APK is already configured.

GitHub Actions builds the debug APK and runs the emulator suite. A successful run publishes `arete-native-debug` and `arete-emulator-results`. The compiled-only artifact can also appear when device verification fails.

## Installation and backups

Android requires updates to use the same signing certificate as the installed app. Debug signing keys can differ between computers and GitHub runners. Use Settings → Export tracking backup before replacing an installation signed with a different key. A tracking backup preserves habits, tasks, goals, lessons and journal entries. Keep original EPUB and STL files for re-import. Preserve a stable private signing key for future installs and updates.

Open **Settings → Alerts** to see whether notifications, alarm sound, exact timing, and lock-screen popups are available. Tap **Test alert in 20 seconds** and lock the phone to try the actual task reminder channel. The screen records whether Android posted the test. On Samsung, check Battery → Background usage limits if the phone puts Aretē in Sleeping apps or Deep sleeping apps.

## Current scope

The EPUB reader supports DRM-free EPUB 2/3 text, chapter navigation, adjustable font size and saved reading position. Covers, full-fidelity page layout, highlights, notes and search are future work. Import limits are 20 MB compressed, 48 MB expanded and 3 million extracted characters. Source-text links open the browser and identify editions where available.

The current curriculum contains nine lessons and the habit history covers seven and 28 days. Recurring tasks, subtasks, an expanded curriculum, and more bundled sculptures are future work.

Code and original graphics are MIT-licensed. Third-party assets and source texts retain their own terms. See [asset credits](DESIGN.md).
