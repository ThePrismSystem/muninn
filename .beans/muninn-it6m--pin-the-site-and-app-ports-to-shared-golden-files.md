---
# muninn-it6m
title: Pin the site and app ports to shared golden files
status: completed
type: task
priority: high
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T02:08:56Z
parent: muninn-eedx
---

CompareView.kt, Format.kt, Names.kt, Ranking.kt, DeltaGraph.kt and SessionSummary.kt are hand ports with hand-copied cases; two compare cases are missing on the app side. Have the site tests write each module's output for the sample to golden files and the Kotlin tests read them.

## Summary of Changes

site/src/lib/golden.test.ts writes what the site's format, names, compare, view and graph modules make of the sample to shared/fixtures/golden through toMatchFileSnapshot, and shared's score test writes run-score.json. The app's GoldenTest holds every field the site gives to the same value on the app's object, by name; SessionSummaryTest checks runScore against run-score.json. They caught two differences, both fixed here: the site wrote "all 30 games" with a plain space, and the app's runScore lacked shared's MIN_RUN_SCORE floor. The two compare cases the app was missing are ported. Prettier and cspell skip the golden folder, and CLAUDE.md says how to write the files again.
