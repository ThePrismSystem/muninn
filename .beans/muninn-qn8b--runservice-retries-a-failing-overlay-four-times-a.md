---
# muninn-qn8b
title: RunService retries a failing overlay four times a second
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

recording/RunService.kt:150-184 rebuilds the window on every phase update after addView throws. Stop until overlays are allowed again.
