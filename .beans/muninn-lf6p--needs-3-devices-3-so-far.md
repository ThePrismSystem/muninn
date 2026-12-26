---
# muninn-lf6p
title: Needs 3 devices · 3 so far
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T02:11:43Z
parent: muninn-eedx
---

site/src/lib/view.ts:245-252,319-323 counts devices behind drivers for another GPU and untrusted ones. Count only this GPU's drivers and say not ranked yet once the count is reached. Same in the app's port.

## Summary of Changes

The home line counts only devices behind drivers built for this GPU, on the site and in the app. Once that count reaches minDevices and the player still isn't ranked, it reads "Not ranked yet · N devices" in place of "Needs 3 devices · 3 so far". Tests on both sides cover a driver for another GPU and an unranked driver with enough devices.
