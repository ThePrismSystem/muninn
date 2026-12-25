---
# muninn-u711
title: No job sets timeout-minutes
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:53:01Z
parent: muninn-t7z4
---

A hung intake run holds its concurrency group for up to 6 hours. Set a timeout on every job.

## Summary of Changes

Every job in every workflow sets timeout-minutes: 5 to 15 for checks, deploys and the small nightly jobs, 20 for each intake run, and 30 for the Android jobs, CodeQL, the nightly publish and the release build.
