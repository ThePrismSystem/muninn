---
# muninn-gdwy
title: Settings changed while the player is open aren't checked for that run
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T23:17:12Z
parent: muninn-i8nr
---

app/ThorWatch.kt:10 checks only when the owner leaves Muninn; capture/RunRecorder.kt:136-155 never re-reads. Read the shell settings at capture start and end and mark the run if they moved.

## Summary of Changes

RunRecorder reads the Thor's settings through the settings reader (no ClusterTune prompt) as each capture starts and ends, and compares them with what the session's Start read, carried in RunRequest. A run where a setting moved has settingsMoved set, so complete() is false and the record-again screen says a setting changed during the run. A reading that fails doesn't mark the run.
