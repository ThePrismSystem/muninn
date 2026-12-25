---
# muninn-5tnw
title: sessions.json and runs.csv publish phone text unfiltered
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:23:24Z
parent: muninn-e65w
---

scoring/src/publish.ts:60-94 spreads playerVersion, performanceMode, fanSetting, the tuner profile, gpu, androidBuild and stock versions as sent. The top run already filters them. Build every published file from one public session that applies the same filters.

## Summary of Changes

scoring/src/public-session.ts builds the one public view of a session: an allowlist of fields with the device as its pseudonym, and each piece of phone text (player version, performance mode, fan setting and speed, tuner profile, GPU, Android build, stock driver version) kept only when it matches a known value or a pattern in shared/src/runs/settings.ts, else null. sessions.json, runs.csv and the top run all read it. The CSV formula guard is tested on its own, since no published text can reach it now.
