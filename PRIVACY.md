# ARETĒ Privacy Policy

Last updated December 10, 2026

Modern Seneca Studio operates ARETĒ, an Android app for calendars, tasks, habits, reminders, and spoken daily reviews. For privacy questions or requests, email modernsenecastudio.support@gmail.com.

## Information on your device

You can use the planner without an account. ARETĒ stores your tasks, habits, reminders, journals, app preferences, and any photo you pick for your profile in the app's storage on your device. If you connect a calendar, ARETĒ reads the calendar entries you allow so it can show your schedule and send any linked reminders you enable. ARETĒ does not sync your planner data to an ARETĒ account. If you export a backup, you choose where to store or share that copy.

## Optional sign-in

Email and Google sign-in use Firebase Authentication. Firebase processes your email address, account identifier, authentication credentials or tokens, and profile information from your chosen sign-in provider, which can include your name and profile image. ARETĒ uses the account to sign you in and verify access to optional hosted AI features. If you use a Google profile image, the app may fetch that image from Google's servers.

## Voice input and hosted AI

Call Aura can listen for an interruption while it speaks, using Android's on-device recognizer on supported phones with microphone permission. Listening is limited to the open call. You can turn off hands-free listening, end the call, or type. An explicit tap on Talk can use your phone's speech service. Rescheduling checks your planner locally and requires confirmation. If you choose Ask ARETĒ AI, the question, current date and time zone go to the hosted planner.

If you use voice input, ARETĒ asks Android's speech recognizer to turn microphone audio into text. It prefers on-device recognition when available. Your selected speech service may process the audio online when on-device recognition is unavailable. ARETĒ's planning service receives the resulting text when you choose an online planning feature.

A hosted planning request sends the words you enter or dictate, the selected date, and your time zone to ARETĒ's Cloudflare Worker for processing by Cloudflare Workers AI. The service also receives a Firebase authentication token to verify your account. If the Daily AI briefing is enabled on a connected account, the app can request wording based on your counts of meetings, open tasks, and remaining habits. Include only information you want the service to process. You can turn the daily briefing off and use the local planner without hosted AI.

The optional online review voice in ARETĒ 0.12.0 and later sends the time-of-day period, calendar and checklist counts, the local time of the next event if available, the selected voice, and an authentication token. ARETĒ generates a short narration from those details. The online voice request excludes Health Connect records and totals, event titles, and your name. Phone voice can read your review on your device.

In ARETĒ 0.11.9 and earlier versions with hosted review voices, enabling an online review voice could send available step, sleep, and workout totals along with the review summary. Use Phone voice on those versions to keep review totals on your device.

From version 0.12.1, you can report AI output from inside ARETĒ. Sending a report is optional. The report includes the category, app version, feature, a random reference, and any details you type. ARETĒ verifies your sign-in before accepting the report. It does not attach your account ID, prompt, schedule, or transcript to the saved report. Reports help us investigate problems and improve AI safety. We delete reports from active storage after about 30 days. Managed backups may retain copies temporarily until they expire.

## Health Connect and weather

If you permit access in Health Connect, ARETĒ reads steps, sleep, and exercise to display summaries in the planner, supported widgets, and on-device spoken reviews. ARETĒ does not write health records. From 0.12.0, Health Connect totals stay on your device even when you enable an online review voice. You can revoke access in Health Connect.

The optional weather feature sends your city search or the coordinates of the city you select to Open-Meteo so it can return place suggestions and forecasts. ARETĒ does not ask for your device location.

## Service providers and retention

ARETĒ uses Firebase Authentication, Cloudflare Workers AI, and Open-Meteo to provide the features described above. These providers may process network and service information, such as IP addresses, for operation and security. ARETĒ does not sell personal data or use it for advertising. The ARETĒ Worker is configured with request observability disabled and does not keep a history of prompts or review audio in an ARETĒ database. Account information stays in Firebase while your account is active. Information needed to verify or record a deletion request or meet a legal obligation may be retained for that purpose.

## Your choices and account deletion

In the app, open Settings → Profile → Manage account → Delete account. You may need to confirm your sign-in before deletion. This deletes your ARETĒ sign-in account, its Firebase account profile, and its saved profile photo on that device. If you cannot access the app, see https://modernseneca.github.io/ARETE/delete-account/ or email modernsenecastudio.support@gmail.com with the subject “Delete my ARETĒ account.”

Planner records are stored separately on the device. To remove them, clear ARETĒ's storage in Android Settings. Delete any previously exported copies separately. Deleting an ARETĒ account does not delete your Google account or records stored by your calendar provider or Health Connect.
