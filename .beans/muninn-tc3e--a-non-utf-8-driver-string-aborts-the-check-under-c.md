---
# muninn-tc3e
title: A non-UTF-8 driver string aborts the check under CheckJNI
status: todo
type: bug
priority: low
tags:
  - bench
created_at: 2026-12-21T15:37:18Z
updated_at: 2026-12-21T15:37:18Z
parent: muninn-oaxe
---

`NewStringUTF` gets raw driver strings. From #20's final review.
