---
# muninn-gdwy
title: Settings changed while the player is open aren't checked for that run
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

app/ThorWatch.kt:10 checks only when the owner leaves Muninn; capture/RunRecorder.kt:136-155 never re-reads. Read the shell settings at capture start and end and mark the run if they moved.
