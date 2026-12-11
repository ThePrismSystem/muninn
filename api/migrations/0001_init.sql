-- Devices, sessions and the pair ratios the hold check reads. IP counts live in
-- KV, so they expire on their own and never reach D1's backups.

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
  status TEXT NOT NULL CHECK (status IN ('accepted', 'held', 'hidden')),
  -- The submission JSON exactly as the device signed it.
  body TEXT NOT NULL
);

CREATE INDEX sessions_by_device ON sessions (device_key, submitted_at);

CREATE TABLE pair_ratios (
  session_id TEXT NOT NULL REFERENCES sessions (id),
  device_key TEXT NOT NULL,
  gpu_group TEXT NOT NULL,
  console TEXT NOT NULL,
  player TEXT NOT NULL,
  game TEXT NOT NULL,
  a TEXT NOT NULL,
  b TEXT NOT NULL,
  log_ratio REAL NOT NULL,
  PRIMARY KEY (session_id, a, b)
);

CREATE INDEX pair_ratios_by_combo ON pair_ratios (gpu_group, console, player, game, a, b);
