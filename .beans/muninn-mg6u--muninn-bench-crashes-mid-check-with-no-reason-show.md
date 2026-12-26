---
# muninn-mg6u
title: Muninn Bench crashes mid-check with no reason shown
status: scrapped
type: bug
priority: low
tags:
  - bench
created_at: 2026-12-21T15:37:18Z
updated_at: 2026-12-25T20:26:25Z
parent: muninn-oaxe
---

An IOException while saving the index, or a RemoteException during a check, crashes Muninn Bench mid-check. From #20's final review.

## Reasons for Scrapping

The owner dropped the built-in benchmark on 2026-12-25. Muninn Bench, the scene renderer, the player profiles and Muninn's benchmark code were removed in the audit remediation (epic muninn-glqt), so this has nothing left to apply to.
