---
# muninn-ktl6
title: Driver ids are split by hand in six places
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:21:12Z
parent: muninn-eedx
---

`stock` or `<source>@<release>` is parsed with slice/indexOf or substringBefore in names.ts, compare.ts, results.ts, Names.kt, Ranking.kt and DriverPanel.kt. Parse it once per language.

## Summary of Changes

shared exports driverIdParts, which reads "stock" as null and "<source>@<release>" as its two parts (a bare source id has an empty release); the site's names and unranked caption, scoring's forThisGpu and its test fixtures use it. The app's driverIdParts in Names.kt reads ids the same way for driverName, unrankedCaption and the driver panel. Both sides test stock, a release with an @ in it and a bare source id.
