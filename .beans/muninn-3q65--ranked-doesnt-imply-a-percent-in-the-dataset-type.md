---
# muninn-3q65
title: ranked doesn't imply a percent in the dataset type
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-25T19:39:25Z
parent: muninn-eedx
---

shared/src/dataset/schema.ts:18-27. Consumers re-derive it (Ranking.kt:19, sortDrivers). Make ranked entries carry a number.
