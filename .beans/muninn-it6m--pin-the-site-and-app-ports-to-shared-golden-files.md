---
# muninn-it6m
title: Pin the site and app ports to shared golden files
status: todo
type: task
priority: high
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-eedx
---

CompareView.kt, Format.kt, Names.kt, Ranking.kt, DeltaGraph.kt and SessionSummary.kt are hand ports with hand-copied cases; two compare cases are missing on the app side. Have the site tests write each module's output for the sample to golden files and the Kotlin tests read them.
