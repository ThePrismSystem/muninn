---
# muninn-ktl6
title: Driver ids are split by hand in six places
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-25T19:39:25Z
parent: muninn-eedx
---

"stock" or "<source>@<release>" is parsed with slice/indexOf or substringBefore in names.ts, compare.ts, results.ts, Names.kt, Ranking.kt and DriverPanel.kt. Parse it once per language.
