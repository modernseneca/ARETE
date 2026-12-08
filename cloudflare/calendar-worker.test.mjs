import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const code = await readFile(new URL('./calendar-worker.js', import.meta.url), 'utf8');
const worker = (await import('data:text/javascript;base64,' + Buffer.from(code).toString('base64'))).default;
const project = 'arete-b5cb9';
const generated = await crypto.subtle.generateKey(
    { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' },
    true, ['sign', 'verify']
);
const jwk = { ...await crypto.subtle.exportKey('jwk', generated.publicKey), kid: 'example_1' };
const actualFetch = globalThis.fetch;
globalThis.fetch = async url => {
    assert.equal(new URL(url).hostname, 'www.googleapis.com');
    return Response.json({keys: [jwk]}, {headers: {'Cache-Control': 'public, max-age=300'}});
};
const now = Math.floor(Date.now() / 1000);
const to64 = value => Buffer.from(JSON.stringify(value)).toString('base64url');
async function sign(claims, header = {}) {
    const first = to64({alg: 'RS256', kid: jwk.kid, ...header});
    const second = to64({
        iss: 'https://securetoken.google.com/' + project, aud: project, sub: 'test-user',
        email_verified: true, firebase: {sign_in_provider: 'password'}, auth_time: now - 30, iat: now - 10, exp: now + 3590, ...claims
    });
    const data = first + '.' + second;
    const signature = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', generated.privateKey, Buffer.from(data));
    return data + '.' + Buffer.from(signature).toString('base64url');
}
const keys = [];
let inferences = 0;
const voiceCalls = [];
const exampleAudio = new Uint8Array([255, 251, 144, 100]);
const env = {
    FIREBASE_PROJECT_ID: project,
    CALENDAR_ACCESS_TOKEN: 'local-manual-test-secret-024',
    CALENDAR_LIMIT: {limit: async ({key}) => (keys.push(key), {success: true})},
    AI: {run: async (model, input) => {
        if (model === '@cf/deepgram/aura-2-en' || model === '@cf/deepgram/aura-1') {
            voiceCalls.push({model, ...input});
            return new Response(exampleAudio).body;
        }
        inferences++;
        return {response: {answer: 'A', draft: null}};
    }}
};
async function request(token, over = env) {
    const headers = {'Content-Type': 'application/json'};
    if (token !== undefined) headers.Authorization = 'Bearer ' + token;
    return worker.fetch(new Request('https://worker.example/plan', {
        method: 'POST', headers,
        body: JSON.stringify({date: '2026-12-04', timezone: 'Africa/Dar_es_Salaam', prompt: 'Plan a focus block'})
    }), over);
}
const stats = {
    phase: 'morning', variation: 1, meetings: 2, remainingMeetings: 1,
    tasksDone: 3, tasksOpen: 1, habitsDone: 1, habitsOpen: 2,
    sleepMinutes: 432, steps: 2414, workoutMinutes: 18, nextMeetingMinutes: 825
};
async function review(token, body = stats, over = env) {
    const headers = {'Content-Type': 'application/json'};
    if (token !== undefined) headers.Authorization = 'Bearer ' + token;
    return worker.fetch(new Request('https://worker.example/review/voice', {
        method: 'POST', headers, body: JSON.stringify(body)
    }), over);
}
try {
    assert.equal((await request()).status, 401);
    for (const claims of [
        {aud: 'other-project'}, {iss: 'https://securetoken.google.com/other-project'},
        {email_verified: false}, {firebase: {sign_in_provider: 'anonymous'}}, {exp: now - 1}, {sub: ''}, {iat: now + 300}
    ]) {
        assert.equal((await request(await sign(claims))).status, 401);
    }
    assert.equal((await request(await sign({}, {alg: 'none'}))).status, 401);
    assert.equal((await request(await sign({}, {kid: 'unknown'}))).status, 401);
    const signed = await sign({});
    const forged = signed.slice(0, signed.lastIndexOf('.') + 1) + Buffer.alloc(256).toString('base64url');
    assert.equal((await request(forged)).status, 401);
    assert.equal(inferences, 0);
    const good = await request(signed);
    assert.equal(good.status, 200);
    assert.equal((await good.json()).answer, 'A');
    assert.deepEqual(keys, ['calendar-plans', 'account:test-user']);
    assert.equal((await request(signed, {...env, CALENDAR_LIMIT: {limit: async () => ({success: false})}})).status, 429);
    assert.equal((await request(env.CALENDAR_ACCESS_TOKEN)).status, 200);
    assert.equal(inferences, 2);
    console.log('PASS Worker signature, audience and issuer, verified email, expiration, rate limits, manual compatibility, and inference gating');

    assert.equal((await review()).status, 401);
    assert.equal((await review(env.CALENDAR_ACCESS_TOKEN)).status, 401);
    assert.equal((await review(await sign({email_verified: false}))).status, 401);
    assert.equal((await review(forged)).status, 401);
    assert.equal((await review(signed, stats, {...env, CALENDAR_LIMIT: undefined})).status, 503);
    assert.equal((await review(signed, stats, {...env, CALENDAR_LIMIT: {limit: async ({key}) => ({success: key === 'review-voice'})}})).status, 429);
    for (const invalid of [
        {...stats, text: 'Please say anything'}, {...stats, title: 'Private entry'}, {...stats, phase: 'night'},
        {...stats, meetings: '2'}, {...stats, tasksDone: -1}, {...stats, steps: 200001}, {...stats, sleepMinutes: 1500},
        {...stats, meetings: 0}, {...stats, remainingMeetings: 0}, {...stats, nextMeetingMinutes: 1440},
        {...stats, workoutMinutes: ['18']}, {...stats, tasksOpen: null}, {...stats, variation: 4},
        {...stats, voice: 'custom'}, {...stats, voice: 'phone'}, {...stats, voice: 'Helios'},
        {...stats, voice: 'constructor'}, {...stats, voice: '__proto__'}, {...stats, voice: null},
        {...stats, voice: ['helios']}, {...stats, voice: {id: 'pandora'}}
    ]) {
        assert.equal((await review(signed, invalid)).status, 400);
    }
    assert.equal((await review(signed, {...stats, title: 'a'.repeat(8500)})).status, 413);
    assert.equal(voiceCalls.length, 0);

    keys.length = 0;
    for (const phase of ['morning', 'afternoon', 'evening']) {
        const audio = await review(signed, {...stats, phase});
        assert.equal(audio.status, 200);
        assert.equal(audio.headers.get('Content-Type'), 'audio/mpeg');
        assert.equal(audio.headers.get('Cache-Control'), 'no-store');
        assert.equal(audio.headers.get('X-Arete-Voice'), 'draco');
        assert.deepEqual(new Uint8Array(await audio.arrayBuffer()), exampleAudio);
    }
    assert.deepEqual(keys, Array(3).fill(['review-voice', 'review-voice:account:test-user']).flat());
    assert.deepEqual(voiceCalls.map(call => [call.speaker, call.encoding]), Array(3).fill(['draco', 'mp3']));
    assert.match(voiceCalls[0].text, /^Good morning!.+7 hours and 12 minutes.+2 meetings.+1:45 p\.m\./);
    assert.match(voiceCalls[1].text, /^Good afternoon!.+Nice work!.+3 tasks.+1 meeting.+2,414 steps/);
    assert.match(voiceCalls[2].text, /^Good evening!.+workout time came to 18 minutes.+Carry forward.+Good night!$/);

    const allDayOnly = {...stats, phase: 'morning', sleepMinutes: null, nextMeetingMinutes: null};
    assert.equal((await review(signed, allDayOnly)).status, 200);
    assert.match(voiceCalls[3].text, /don't have a sleep total/);
    assert.doesNotMatch(voiceCalls[3].text, /next timed meeting/);
    assert.equal((await review(signed, {...allDayOnly, variation: 2})).status, 200);
    assert.notEqual(voiceCalls[3].text, voiceCalls[4].text);
    assert.equal((await review(signed, stats, {...env, AI: {run: async () => ({})}})).status, 502);

    const voiceOptions = [
        ['helios', '@cf/deepgram/aura-1'], ['draco', '@cf/deepgram/aura-2-en'], ['pandora', '@cf/deepgram/aura-2-en']
    ];
    keys.length = 0;
    const firstVoice = voiceCalls.length;
    for (const [voice, model] of voiceOptions) {
        const audio = await review(signed, {...stats, voice});
        assert.equal(audio.status, 200);
        assert.equal(audio.headers.get('X-Arete-Voice'), voice);
        assert.deepEqual(new Uint8Array(await audio.arrayBuffer()), exampleAudio);
        assert.deepEqual(voiceCalls.at(-1), {model, text: voiceCalls[0].text, speaker: voice, encoding: 'mp3'});
    }
    assert.equal(voiceCalls.length - firstVoice, voiceOptions.length);
    assert.deepEqual(keys, Array(voiceOptions.length).fill(['review-voice', 'review-voice:account:test-user']).flat());
    const emptyDay = {phase: 'afternoon', meetings: 0, remainingMeetings: 0, tasksDone: 0, tasksOpen: 0,
        habitsDone: 0, habitsOpen: 0, voice: 'helios'};
    assert.equal((await review(signed, emptyDay)).status, 200);
    assert.match(voiceCalls.at(-1).text, /^Good afternoon!.+No tasks or habit check-ins are marked done yet\./);
    assert.doesNotMatch(voiceCalls.at(-1).text, /Nice work|\d+ steps|Carry forward/);
    assert.equal((await review(signed, {...emptyDay, phase: 'evening', tasksOpen: 1, habitsDone: 1})).status, 200);
    assert.match(voiceCalls.at(-1).text, /Nice work! You checked in on 1 habit.+1 task on your list.+Carry forward/);
    console.log('PASS review voice verified-account access, inputs and privacy, independent limits, phase wording, and all British speaker routes');
} finally {
    globalThis.fetch = actualFetch;
}
