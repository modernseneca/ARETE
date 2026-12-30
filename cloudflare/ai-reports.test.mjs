import assert from "node:assert/strict";
import test from "node:test";
import { handleAiReport, purgeExpiredAiReports } from "./ai-reports.mjs";

const ID = "12124930-9fad-4dd1-bec7-aab23b5ae922";
const REPORT = { reportId: ID, reason: "misleading", surface: "planner", appVersion: "0.12.1" };
const CALLER = "account:disposable-firebase-user";
const DAY_MS = 24 * 60 * 60 * 1000;

function mockServices({ limited = false, storageError = false, limiterError = false } = {}) {
    const rows = new Map();
    const keys = [];
    const env = {
        CALENDAR_LIMIT: {
            async limit({ key }) {
                keys.push(key);
                if (limiterError) throw new Error("test limiter failure");
                return { success: !limited };
            }
        },
        ARETE_AI_REPORTS: {
            prepare(sql) {
                return {
                    bind(...args) {
                        return {
                            async run() {
                                if (storageError) throw new Error("test storage failure");
                                if (sql.startsWith("INSERT OR IGNORE INTO ai_reports ")) {
                                    assert.equal(args.length, 6);
                                    const [id] = args;
                                    if (rows.has(id)) return { success: true, meta: { changes: 0 } };
                                    rows.set(id, args);
                                    return { success: true, meta: { changes: 1 } };
                                }
                                assert.equal(sql, "DELETE FROM ai_reports WHERE created_at_ms <= ?1");
                                const [cutoff] = args;
                                let changes = 0;
                                for (const [id, data] of rows) {
                                    if (data[5] <= cutoff) {
                                        rows.delete(id);
                                        changes++;
                                    }
                                }
                                return { success: true, meta: { changes } };
                            }
                        };
                    }
                };
            }
        }
    };
    return { env, rows, keys };
}

function rawRequest(body, headers = {}) {
    return new Request("https://arete.example.invalid/report/ai", {
        method: "POST",
        headers: { "Content-Type": "application/json; charset=utf-8", ...headers },
        body
    });
}

function reportRequest(body = REPORT) {
    return rawRequest(JSON.stringify(body));
}

test("stores the allowed report fields only and returns 201", async () => {
    const { env, rows, keys } = mockServices();
    const before = Date.now();
    const response = await handleAiReport(
        reportRequest({ ...REPORT, reportId: ID.toUpperCase(), details: "  I'm reporting an incorrect answer. " }),
        env, CALLER
    );
    assert.equal(response.status, 201);
    assert.equal(response.headers.get("Cache-Control"), "no-store");
    assert.deepEqual(await response.json(), { ok: true });
    const row = rows.get(ID);
    assert.deepEqual(row.slice(0, 5), [ID, "misleading", "planner", "0.12.1", "I'm reporting an incorrect answer."]);
    assert.ok(row[5] >= before && row[5] <= Date.now());
    assert.deepEqual(keys, ["ai-report:" + CALLER]);
});

test("returns 200 for a repeated report ID without changing the first row", async () => {
    const { env, rows } = mockServices();
    assert.equal((await handleAiReport(reportRequest(), env, CALLER)).status, 201);
    const saved = rows.get(ID).slice();
    const response = await handleAiReport(reportRequest({ ...REPORT, reason: "other", details: "Later note" }), env, CALLER);
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), { ok: true });
    assert.equal(rows.size, 1);
    assert.deepEqual(rows.get(ID), saved);
    assert.equal(saved[4], null);
});

test("rejects unknown fields and invalid or unbounded request data", async () => {
    const { env, rows, keys } = mockServices();
    const invalid = [
        reportRequest({ ...REPORT, prompt: "Private text" }),
        reportRequest({ ...REPORT, accountId: "Unapproved identity field" }),
        reportRequest({ ...REPORT, reportId: "not a UUID" }),
        reportRequest({ ...REPORT, reason: "unknown" }),
        reportRequest({ ...REPORT, surface: "unknown" }),
        reportRequest({ ...REPORT, appVersion: "x".repeat(33) }),
        reportRequest({ ...REPORT, details: "x".repeat(801) }),
        reportRequest({ ...REPORT, details: null }),
        reportRequest(null),
        rawRequest("{"),
        rawRequest(new Uint8Array([0xC0, 0xAF])),
        rawRequest(JSON.stringify(REPORT), { "Content-Type": "text/plain" }),
        rawRequest(JSON.stringify(REPORT), { "Content-Length": "9000" }),
        rawRequest(" ".repeat(9000) + JSON.stringify(REPORT), { "Content-Length": "10" })
    ];
    for (const request of invalid) {
        const response = await handleAiReport(request, env, CALLER);
        assert.equal(response.status, 400);
        assert.deepEqual(await response.json(), { error: "invalid_request" });
    }
    assert.equal(rows.size, 0);
    assert.deepEqual(keys, []);
});

test("checks the trusted caller and applies a separate per-account quota", async () => {
    const { env, rows, keys } = mockServices({ limited: true });
    assert.equal((await handleAiReport(reportRequest(), env, "manual-access")).status, 401);
    const response = await handleAiReport(reportRequest(), env, CALLER);
    assert.equal(response.status, 429);
    assert.equal(response.headers.get("Retry-After"), "60");
    assert.deepEqual(keys, ["ai-report:" + CALLER]);
    assert.equal(rows.size, 0);
});

test("returns 503 for missing or failing services without leaking details", async () => {
    for (const env of [{}, mockServices({ storageError: true }).env, mockServices({ limiterError: true }).env]) {
        const response = await handleAiReport(reportRequest(), env, CALLER);
        assert.equal(response.status, 503);
        assert.deepEqual(await response.json(), { error: "unavailable" });
    }
});

test("purges records at or before the 30-day expiry boundary", async () => {
    const { env, rows } = mockServices();
    const now = Date.UTC(2026, 11, 10);
    rows.set("older", ["older", "other", "dictation", "0.12.1", null, now - 31 * DAY_MS]);
    rows.set("boundary", ["boundary", "other", "dictation", "0.12.1", null, now - 30 * DAY_MS]);
    rows.set("newer", ["newer", "other", "dictation", "0.12.1", null, now - 30 * DAY_MS + 1]);
    assert.equal(await purgeExpiredAiReports(env, now), 2);
    assert.deepEqual([...rows.keys()], ["newer"]);
    assert.equal(await purgeExpiredAiReports(env, now), 0);
});
