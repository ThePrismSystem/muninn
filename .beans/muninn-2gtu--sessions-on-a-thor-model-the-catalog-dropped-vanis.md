---
# muninn-2gtu
title: Sessions on a Thor model the catalog dropped vanish from scores silently
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:39:00Z
parent: muninn-e65w
---

scoring/src/results.ts:45 returns [] for an unknown gpu group with no log, while the downloads keep them. Count and report them like left-out releases.

## Summary of Changes

results.ts droppedModels counts the accepted, visible sessions on each Thor model the catalog no longer lists, and score build prints a line for each, so the sessions the scores leave out are no longer silent. The hourly check already refuses an unknown model, so only sessions from before a model was dropped can show up here.
