---
# muninn-au3q
title: A timeout in the timeline probe can hang the visit's teardown
status: scrapped
type: bug
priority: low
tags:
  - bench
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-25T20:26:25Z
parent: muninn-oaxe
---

If the probe's fence wait times out, its cleanup destroys objects still in use, and the device wait at teardown has no timeout (submission.cpp:226-230). From #22's final review.

## Reasons for Scrapping

The owner dropped the built-in benchmark on 2026-12-25. Muninn Bench, the scene renderer, the player profiles and Muninn's benchmark code were removed in the audit remediation (epic muninn-glqt), so this has nothing left to apply to.
