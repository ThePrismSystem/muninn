---
# muninn-au3q
title: A timeout in the timeline probe can hang the visit's teardown
status: todo
type: bug
priority: low
tags:
  - bench
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-21T15:37:19Z
parent: muninn-oaxe
---

If the probe's fence wait times out, its cleanup destroys objects still in use, and the device wait at teardown has no timeout (submission.cpp:226-230). From #22's final review.
