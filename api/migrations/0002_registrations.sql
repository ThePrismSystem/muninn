-- New devices per network, counted here in place of KV: one conditional insert holds the
-- daily limit under parallel requests, and counting costs no KV list operations. A row holds
-- the keyed hash of the network, never its address, and goes once it's a day old.

CREATE TABLE registrations (
  network TEXT NOT NULL,
  registered_at TEXT NOT NULL
);

CREATE INDEX registrations_by_network ON registrations (network, registered_at);

CREATE INDEX registrations_by_time ON registrations (registered_at);
