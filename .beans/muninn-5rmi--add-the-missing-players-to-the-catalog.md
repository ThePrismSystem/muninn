---
# muninn-5rmi
title: Add the missing players to the catalog
status: completed
type: task
priority: high
tags:
  - catalog
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T16:06:08Z
parent: muninn-whtc
---

Confirm each one's package names, consoles and driver steps from its own source before
adding it, as the catalog README asks.

- [x] Cherry Native (skoghostz/cherry-native): Switch and Switch 2, forked from Peanuts and
      Banana Native
- [x] 3decker-NX (3decker/3decker-NX), a Peanuts Native fork, for Switch and Switch 2
- [x] Eden, the official build
- [x] PPSSPP and PPSSPP Gold, which have an AdrenoTools driver manager
- [x] Vita3K, the official build
- [x] XenDroid, the original that Xendroid+ forks
- [x] aX360e (Xbox 360, from aPS3e's developer)
- [x] X360 Mobile (Ashnar2602/X360-Mobile---OFFICIAL)
- [x] RPCSX (PS3), found in the last search
- [x] Search once more for players missed here

## Left out

- DroidPlay Core builds a separate app for each game, so it has no package name to list.
- Citron has no official source left to confirm it from.
- Eden's optimized build uses Genshin Impact's package name.
- 3decker-NX's GameCube, Wii, Wii U and 3DS sides: they run in Dolphin, Cemu and Azahar, built
  into the app, and nothing confirms that its driver setting reaches them.
- Flycast needs a Dreamcast console and games list first, so it has its own bean.

## Summary of Changes

Nine players joined the catalog, which now has 31. Each one's package, consoles, renderers and
driver steps come from its own source, release APK or store page. X360 Mobile is closed source,
so its steps come from the labels in its APK. All nine still need checking on the Thor
(muninn-j224).
