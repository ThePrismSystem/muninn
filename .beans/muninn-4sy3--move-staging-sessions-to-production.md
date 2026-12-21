---
# muninn-4sy3
title: Move staging sessions to production
status: todo
type: task
priority: high
tags:
  - api
  - scoring
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:37:05Z
parent: muninn-8m51
blocked_by:
  - muninn-5dvi
---

The owner's sessions so far went to staging, since debug builds send there, and they are
real runs that should count. Production's dataset had no results on 2026-12-21.

- Debug and release builds see different Android IDs (the signing key scopes it), and each
  environment hashes the ID with its own secret, so staging device keys won't match
  production. Re-key the moved sessions to the release build's production device once it
  has sent one session.
- Move only the Thor's real runs. Emulator test sessions stay behind.
- Copy each session's stored body and its row, then run the intake and the nightly scoring.
- Production is outward facing: confirm with the owner before writing to it.
