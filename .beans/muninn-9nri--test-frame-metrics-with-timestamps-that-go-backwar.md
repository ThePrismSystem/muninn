---
# muninn-9nri
title: Test frame metrics with timestamps that go backwards
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:41:43Z
parent: muninn-i8nr
---

shared/src/scoring/metrics.ts:141-152 has no such case, though the app's live average uses it.

## Summary of Changes

shared's metrics tests and the app's MetricsTest both check frame times that go backwards: the backwards step starts no interval, and the next frame is measured from the earlier time.
