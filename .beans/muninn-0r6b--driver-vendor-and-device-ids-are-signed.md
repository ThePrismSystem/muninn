---
# muninn-0r6b
title: Driver vendor and device ids are signed
status: todo
type: bug
priority: low
tags:
  - bench
created_at: 2026-12-21T15:37:18Z
updated_at: 2026-12-21T15:37:18Z
parent: muninn-oaxe
---

`DriverProperties.vendorId` and `deviceId` are `Int`, while Vulkan's are `uint32`. From #20's final review.
