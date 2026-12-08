# ARETĒ Cloudflare AI

The ARETĒ app uses the deployed Worker’s HTTPS `POST /plan` route. Sign in to a verified ARETĒ account to use it. The Worker checks the Firebase token’s signature, project and verified account status before forwarding a request to Workers AI. The request contains its text, selected date and time zone. Optional daily briefings share aggregate counts and use local wording for factual totals. The app locally presents a suggested task or event in an editor for confirmation.

`POST /review/voice` returns a complete narrated review as an MP3. It accepts a verified ARETĒ account and a structured summary containing the part of the day, meeting and checklist counts, the next timed meeting if available, and consented health totals. The Worker accepts no arbitrary review text and adds no names or titles to its script. The optional `voice` selects `helios`, `draco`, or `pandora` for the complete review. Requests without a voice still use Draco. The response identifies its selected voice in the `X-Arete-Voice` header. The Worker turns off observability and caching for the review, and the app plays the audio from memory. On-device playback is also available. [Cloudflare’s Helios model](https://developers.cloudflare.com/workers-ai/models/aura-1/) · [Cloudflare’s Draco and Pandora model](https://developers.cloudflare.com/workers-ai/models/aura-2-en/) · [Deepgram’s voice catalog](https://developers.deepgram.com/docs/tts-models)

## Maintain the Worker

Use the separate ARETĒ configuration in `calendar-wrangler.json`. Its Firebase project must match the Android client configuration. Test the token checks and deploy from an authenticated Wrangler session.

```powershell
node calendar-worker.test.mjs
npx wrangler deploy --config calendar-wrangler.json
```

An independently hosted personal Worker may optionally set `CALENDAR_ACCESS_TOKEN` and use **Settings → AI settings → Custom Cloudflare Worker** for its endpoint and access key.

[Cloudflare Workers AI deployment guide](https://developers.cloudflare.com/workers-ai/get-started/workers-wrangler/) · [Firebase ID token verification](https://firebase.google.com/docs/auth/admin/verify-id-tokens)
