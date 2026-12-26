---
# muninn-sp1z
title: Game titles come from the wrong console
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:48:17Z
parent: muninn-eedx
---

site/src/lib/names.ts:61-67 keys titles by id alone, but ids are unique only per console; 721 shared ids have different titles. The site takes the last console, the app (results/Names.kt:50, plus four inline copies) the first. Look titles up by console and id, through a map, on both sides.

## Summary of Changes

gameTitle takes the console on both sides and looks the title up in a map keyed by console and id: the site's WeakMap cache and a lazy map on the app's Catalog. The app's four inline lookups (RunControl, RecordViews, SetupScreen) now call it. Tests on both sides cover one id with different titles on two consoles.
