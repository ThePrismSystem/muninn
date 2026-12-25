---
# muninn-dfa6
title: Add a branch bound to the Android coverage check
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:55:19Z
parent: muninn-t7z4
---

android/app/build.gradle.kts:122-126 verifies lines only. Add a branch bound.

## Summary of Changes

The Android coverage check also needs 80% of branches covered (83.9% now). A trial at 90 failed as it should.
