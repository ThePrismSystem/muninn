---
# muninn-0r6b
title: Driver vendor and device ids are signed
status: scrapped
type: bug
priority: low
tags:
  - bench
created_at: 2026-12-21T15:37:18Z
updated_at: 2026-12-25T20:26:25Z
parent: muninn-oaxe
---

`DriverProperties.vendorId` and `deviceId` are `Int`, while Vulkan's are `uint32`. From #20's final review.

## Reasons for Scrapping

The owner dropped the built-in benchmark on 2026-12-25. Muninn Bench, the scene renderer, the player profiles and Muninn's benchmark code were removed in the audit remediation (epic muninn-glqt), so this has nothing left to apply to.
