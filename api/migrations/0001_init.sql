-- Devices, sessions and the R2 budget. Session files live in R2; a row holds the
-- checked record (per-run metrics, never frame times). IP counts live in KV, so they
-- expire on their own and never reach D1's backups.

CREATE TABLE devices (
  device_key TEXT PRIMARY KEY,
  pseudonym TEXT NOT NULL UNIQUE,
  public_key TEXT NOT NULL,
  hidden INTEGER NOT NULL DEFAULT 0,
  registered_at TEXT NOT NULL,
  rekeyed_at TEXT
);

CREATE TABLE sessions (
  id TEXT PRIMARY KEY,
  device_key TEXT NOT NULL REFERENCES devices (device_key),
  submitted_at TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('pending', 'accepted', 'held', 'refused', 'hidden')),
  -- The size of the gzip file in R2, released from the budget when the file is deleted;
  -- 0 once released, so it's never released twice.
  raw_bytes INTEGER NOT NULL,
  -- JSON, set by the hourly check: the record once checked, the issues when refused, and
  -- each driver pair next to its median when held.
  record TEXT,
  issues TEXT,
  hold_pairs TEXT
);

CREATE INDEX sessions_by_device ON sessions (device_key, submitted_at);

CREATE INDEX sessions_by_status ON sessions (status, submitted_at);

-- R2 use, so the Worker stops before R2's free tier runs out: Class A and Class B
-- operations per UTC day, and the bytes stored now under ('storage', '').
CREATE TABLE r2_budget (
  kind TEXT NOT NULL,
  day TEXT NOT NULL,
  used INTEGER NOT NULL,
  PRIMARY KEY (kind, day)
);
