---
# muninn-5tnw
title: sessions.json and runs.csv publish phone text unfiltered
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-e65w
---

scoring/src/publish.ts:60-94 spreads playerVersion, performanceMode, fanSetting, the tuner profile, gpu, androidBuild and stock versions as sent. The top run already filters them. Build every published file from one public session that applies the same filters.
