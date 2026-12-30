CREATE TABLE IF NOT EXISTS ai_reports (
    report_id TEXT PRIMARY KEY NOT NULL CHECK (length(report_id) = 36),
    reason TEXT NOT NULL CHECK (reason IN ('offensive', 'misleading', 'other')),
    surface TEXT NOT NULL CHECK (surface IN ('planner', 'dictation')),
    app_version TEXT NOT NULL CHECK (length(app_version) BETWEEN 1 AND 32),
    details TEXT CHECK (details IS NULL OR length(details) <= 800),
    created_at_ms INTEGER NOT NULL CHECK (created_at_ms >= 0)
) WITHOUT ROWID;

CREATE INDEX IF NOT EXISTS ai_reports_created_at ON ai_reports (created_at_ms);
