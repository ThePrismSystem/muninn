---
# muninn-3q65
title: ranked doesn't imply a percent in the dataset type
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:25:23Z
parent: muninn-eedx
---

shared/src/dataset/schema.ts:18-27. Consumers re-derive it (Ranking.kt:19, sortDrivers). Make ranked entries carry a number.

## Summary of Changes

The dataset schema is a union on ranked for both driver summaries and game results: a ranked entry's percent is a number, an unranked one's may be null. Scoring builds both through shared's standing(), and sortDrivers and recommend read the percent without fallbacks. The site's isRanked narrows on ranked alone, and three test fixtures that built a ranked driver without a percent now build an unranked one; the test for that state is gone, since the type rules it out. The app parses the file without the schema, so Ranking.kt's rankedLead stays the place its ranked drivers get their lead, as its comment says.
