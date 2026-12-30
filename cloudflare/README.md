# ARETĒ Cloudflare AI

The ARETĒ app uses the deployed Worker’s HTTPS `POST /plan` route. Sign in to a verified ARETĒ account to use it. The Worker checks the Firebase token’s signature, project and verified account status before forwarding a request to Workers AI. The request contains its text, selected date and time zone. Optional daily briefings share aggregate counts and use local wording for factual totals. The app locally presents a suggested task or event in an editor for confirmation.

`POST /review/voice` returns a narrated planner review as an MP3. It accepts a verified ARETĒ account and a structured summary of the part of day, wording variation, meeting, task and habit counts, and the next timed meeting's time if available. The Worker builds the script from those fields. Updated Android clients keep Health Connect totals and event titles on device. The Worker discards legacy health fields before generating a script so earlier clients can still use online narration. On-device playback can include the health totals. The optional `voice` selects `helios`, `draco`, or `pandora`, with Draco as the default. The response identifies the voice in the `X-Arete-Voice` header. The Worker turns off observability and caching for the review, and the app plays the audio from memory. [Cloudflare’s Helios model](https://developers.cloudflare.com/workers-ai/models/aura-1/) · [Cloudflare’s Draco and Pandora model](https://developers.cloudflare.com/workers-ai/models/aura-2-en/) · [Deepgram’s voice catalog](https://developers.deepgram.com/docs/tts-models)

`POST /report/ai` accepts voluntary reports from verified ARETĒ accounts. Reports are private in the `arete-ai-output-reports` D1 database. View them in the Cloudflare dashboard with `SELECT reason, surface, app_version, details, created_at_ms FROM ai_reports ORDER BY created_at_ms DESC LIMIT 100;`. Treat report text as untrusted. The scheduled Worker removes reports from active storage after 30 days. Cloudflare backup retention is separate.

## Maintain the Worker

Use the separate ARETĒ configuration in `calendar-wrangler.json`. Its Firebase project must match the Android client configuration. Test the token checks and deploy from an authenticated Wrangler session.

```powershell
node --test calendar-worker.test.mjs ai-reports.test.mjs
npx wrangler d1 migrations apply arete-ai-output-reports --remote --config calendar-wrangler.json
npx wrangler deploy --config calendar-wrangler.json
```

An independently hosted personal Worker may optionally set `CALENDAR_ACCESS_TOKEN` and use **Settings → AI settings → Custom Cloudflare Worker** for its endpoint and access key.

[Cloudflare Workers AI deployment guide](https://developers.cloudflare.com/workers-ai/get-started/workers-wrangler/) · [Firebase ID token verification](https://firebase.google.com/docs/auth/admin/verify-id-tokens)
