# Aretē Privacy Policy

Last updated January 2, 2027

Modern Seneca Studio operates Aretē, an Android app for calendars, tasks, habits, reminders, and spoken daily reviews. For privacy questions or requests, email modernsenecastudio.support@gmail.com.

## Information on your device

You can use the planner without an account. Aretē stores your tasks, habits, reminders, journals, app preferences, and any photo you pick for your profile in the app's storage on your device. If you connect a calendar, Aretē reads the calendar entries you allow so it can show your schedule and send any linked reminders you enable. Aretē does not sync your planner data to an Aretē account. If you export a backup, you choose where to store or share that copy.

## Aura memory and drafts

From version 0.21.0, Aura memory is on by default. It looks for patterns in the last 28 days of local task completions, rescheduling and habit check-ins. On first use it can use existing check-in dates and scheduled hours of completed tasks. A scheduled time is kept separate from the hour you checked something off. Older samples are removed when memory is read.

Memory stores local item identifiers, dates, hours where known, postponements and your learning and skip choices. To display a suggestion, Aretē reads the current item name from your planner. When finding time for a task, it checks your schedule and any linked calendar availability on this phone. The memory store excludes titles, notes, profile details, linked calendar events and health records. Routine history stays on your device and is separate from hosted AI. If you enable Daily reminder, the notification can tell you a suggestion is ready without displaying its details.

Open You → Settings → Aura memory to review patterns, pause learning or clear memory. Pausing stops new learning and suggestions. Clearing leaves your planner and habit history intact. If learning is on, it starts again with future activity. Restoring a tracking backup also clears learned routines.

When you leave a new task, event or meeting form with a title or notes, Aretē can save an unfinished draft on this phone. A draft can contain the title, notes, date, times, item type, repeat interval and time saved. Drafts expire seven days after the last save and are removed when the draft list is checked. Saving the item or choosing Cancel removes its draft. Signing in or signing out clears unfinished drafts. Saved plans and routine memory stay on this device across sign-ins. On a shared phone, clear the information you do not want another user to see.

## Optional sign-in

Email and Google sign-in use Firebase Authentication. Firebase processes your email address, account identifier, authentication credentials or tokens, and profile information from your chosen sign-in provider, which can include your name and profile image. Aretē uses the account to sign you in and verify access to optional hosted AI features. If you use a Google profile image, the app may fetch that image from Google's servers.

## Voice input and hosted AI

Call Aura can listen for an interruption while it speaks, using Android's on-device recognizer on supported phones with microphone permission. Listening is limited to the open call. You can turn off hands-free listening, end the call, or type. An explicit tap on Talk can use your phone's speech service. Rescheduling checks your planner locally and requires confirmation. If you choose Ask Aura, the question, current date and time zone go to the hosted planner.

If you use voice input, Aretē asks Android's speech recognizer to turn microphone audio into text. It prefers on-device recognition when available. Your selected speech service may process the audio online when on-device recognition is unavailable. Aretē's planning service receives the resulting text when you choose an online planning feature.

A hosted planning request sends the words you enter or dictate, the selected date, and your time zone to Aretē's Cloudflare Worker for processing by Cloudflare Workers AI. The service also receives a Firebase authentication token to verify your account. If the Daily AI briefing is enabled on a connected account, the app can request wording based on your counts of meetings, open tasks, and remaining habits. Include only information you want the service to process. You can turn the daily briefing off and use the local planner without hosted AI.

The optional online review voice in Aretē 0.12.0 and later sends the time-of-day period, calendar and checklist counts, the local time of the next event if available, the selected voice, and an authentication token. Aretē generates a short narration from those details. The online voice request excludes Health Connect records and totals, event titles, and your name. Phone voice can read your review on your device.

In Aretē 0.11.9 and earlier versions with hosted review voices, enabling an online review voice could send available step, sleep, and workout totals along with the review summary. Use Phone voice on those versions to keep review totals on your device.

From version 0.12.1, you can report AI output from inside Aretē. Sending a report is optional. The report includes the category, app version, feature, a random reference, and any details you type. Aretē verifies your sign-in before accepting the report. It does not attach your account ID, prompt, schedule, or transcript to the saved report. Reports help us investigate problems and improve AI safety. We delete reports from active storage after about 30 days. Managed backups may retain copies temporarily until they expire.

## Health Connect and weather

If you permit access in Health Connect, Aretē reads steps, sleep, and exercise to display summaries in the planner, supported widgets, and on-device spoken reviews. Aretē does not write health records. From 0.12.0, Health Connect totals stay on your device even when you enable an online review voice. You can revoke access in Health Connect.

The optional weather feature sends your city search or the coordinates of the city you select to Open-Meteo so it can return place suggestions and forecasts. Aretē does not ask for your device location.

## Service providers and retention

Aretē uses Firebase Authentication, Cloudflare Workers AI, and Open-Meteo to provide the features described above. These providers may process network and service information, such as IP addresses, for operation and security. Aretē does not sell personal data or use it for advertising. The Aretē Worker is configured with request observability disabled and does not keep a history of prompts or review audio in an Aretē database. Account information stays in Firebase while your account is active. Information needed to verify or record a deletion request or meet a legal obligation may be retained for that purpose.

## Your choices and account deletion

In the app, open Settings → Profile → Manage account → Delete account. You may need to confirm your sign-in before deletion. This deletes your Aretē sign-in account, its Firebase account profile, and its saved profile photo on that device. From version 0.21.0, completing deletion in the app also clears Aura memory and unfinished planner drafts on that device. If you cannot access the app, see https://modernseneca.github.io/ARETE/delete-account/ or email modernsenecastudio.support@gmail.com with the subject “Delete my Aretē account.”

Planner records are stored separately on the device. To remove them, clear Aretē's storage in Android Settings. Delete any previously exported copies separately. Deleting an Aretē account does not delete your Google account or records stored by your calendar provider or Health Connect.
