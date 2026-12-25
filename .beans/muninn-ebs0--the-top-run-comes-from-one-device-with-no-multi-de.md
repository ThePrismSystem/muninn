---
# muninn-ebs0
title: The top run comes from one device with no multi-device checks
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-e65w
---

scoring/src/top-run.ts:73. A single scripted session can set a game's published top run. Take the top run only from ranked driver and game rows.
