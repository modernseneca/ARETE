const MAX_BODY_BYTES = 8192;
const RETENTION_MS = 30 * 24 * 60 * 60 * 1000;
const REPORT_ID = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;
const APP_VERSION = /^[a-z0-9][a-z0-9.+_-]{0,31}$/i;
const FIELDS = new Set(["reportId", "reason", "surface", "appVersion", "details"]);
const REASONS = new Set(["offensive", "misleading", "other"]);
const SURFACES = new Set(["planner", "dictation"]);

function respond(body, status, headers = {}) {
    return Response.json(body, {
        status,
        headers: { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...headers }
    });
}

async function readReport(request) {
    const mediaType = request.headers.get("Content-Type")?.split(";", 1)[0].trim().toLowerCase();
    const length = request.headers.get("Content-Length");
    if (mediaType !== "application/json" || !request.body
        || (length !== null && (!/^\d+$/.test(length) || Number(length) > MAX_BODY_BYTES))) return null;

    const reader = request.body.getReader();
    const buffer = new Uint8Array(MAX_BODY_BYTES);
    let used = 0;
    try {
        while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            if (used + value.byteLength > buffer.length) {
                await reader.cancel();
                return null;
            }
            buffer.set(value, used);
            used += value.byteLength;
        }
        const data = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(buffer.subarray(0, used)));
        if (!data || typeof data !== "object" || Array.isArray(data)
            || Object.keys(data).some(key => !FIELDS.has(key))
            || typeof data.reportId !== "string" || data.reportId.length !== 36 || !REPORT_ID.test(data.reportId)
            || !REASONS.has(data.reason) || !SURFACES.has(data.surface)
            || typeof data.appVersion !== "string" || !APP_VERSION.test(data.appVersion)
            || (Object.hasOwn(data, "details") && (typeof data.details !== "string" || data.details.length > 800))) return null;
        return {
            reportId: data.reportId.toLowerCase(),
            reason: data.reason,
            surface: data.surface,
            appVersion: data.appVersion,
            details: data.details?.trim() || null
        };
    } catch {
        return null;
    } finally {
        reader.releaseLock();
    }
}

/** Receives a caller already verified by the worker's Firebase-only authentication path. */
export async function handleAiReport(request, env, caller) {
    if (request.method !== "POST") return respond({ error: "method_not_allowed" }, 405, { Allow: "POST" });
    if (typeof caller !== "string" || !caller.startsWith("account:") || caller.length === 8) {
        return respond({ error: "access_denied" }, 401);
    }
    if (!env.ARETE_AI_REPORTS?.prepare || !env.CALENDAR_LIMIT?.limit) return respond({ error: "unavailable" }, 503);
    const report = await readReport(request);
    if (!report) return respond({ error: "invalid_request" }, 400);

    try {
        const permitted = await env.CALENDAR_LIMIT.limit({ key: "ai-report:" + caller });
        if (!permitted?.success) return respond({ error: "rate_limited" }, 429, { "Retry-After": "60" });
        const result = await env.ARETE_AI_REPORTS.prepare(
            "INSERT OR IGNORE INTO ai_reports (report_id, reason, surface, app_version, details, created_at_ms) VALUES (?1, ?2, ?3, ?4, ?5, ?6)"
        ).bind(report.reportId, report.reason, report.surface, report.appVersion, report.details, Date.now()).run();
        if (!result.success || (result.meta?.changes !== 0 && result.meta?.changes !== 1)) {
            return respond({ error: "unavailable" }, 503);
        }
        return respond({ ok: true }, result.meta.changes === 1 ? 201 : 200);
    } catch {
        return respond({ error: "unavailable" }, 503);
    }
}

/** Removes expired records from active storage. Cloudflare backup expiry is separate. */
export async function purgeExpiredAiReports(env, now = Date.now()) {
    const result = await env.ARETE_AI_REPORTS.prepare(
        "DELETE FROM ai_reports WHERE created_at_ms <= ?1"
    ).bind(now - RETENTION_MS).run();
    if (!result.success || !Number.isSafeInteger(result.meta?.changes) || result.meta.changes < 0) {
        throw new Error("AI report cleanup failed");
    }
    return result.meta.changes;
}
