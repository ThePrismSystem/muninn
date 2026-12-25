---
# muninn-lf6p
title: Needs 3 devices · 3 so far
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-eedx
---

site/src/lib/view.ts:245-252,319-323 counts devices behind drivers for another GPU and untrusted ones. Count only this GPU's drivers and say not ranked yet once the count is reached. Same in the app's port.
