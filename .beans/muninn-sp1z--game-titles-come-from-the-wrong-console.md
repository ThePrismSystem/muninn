---
# muninn-sp1z
title: Game titles come from the wrong console
status: in-progress
type: bug
priority: high
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:45:15Z
parent: muninn-eedx
---

site/src/lib/names.ts:61-67 keys titles by id alone, but ids are unique only per console; 721 shared ids have different titles. The site takes the last console, the app (results/Names.kt:50, plus four inline copies) the first. Look titles up by console and id, through a map, on both sides.
