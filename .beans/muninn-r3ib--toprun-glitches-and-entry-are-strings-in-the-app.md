---
# muninn-r3ib
title: TopRun glitches and entry are strings in the app
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:32:13Z
parent: muninn-eedx
---

data/Dataset.kt:137,139, compared with literals in TopRunView.kt. Use the existing enums.

## Summary of Changes

The app's TopRun reads glitches as TopRunGlitches (none, minor) and entry as RunEntry (recorded, typed), and TopRunView compares enums. A value added later leaves that top run out through KnownTopRun and keeps the rest of the dataset, which a new DataFormatTest case checks for both fields.
