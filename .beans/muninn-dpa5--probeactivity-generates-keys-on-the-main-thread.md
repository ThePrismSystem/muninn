---
# muninn-dpa5
title: ProbeActivity generates keys on the main thread
status: completed
type: bug
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:39:52Z
parent: muninn-i8nr
---

android/app/src/debug/.../attestation/ProbeActivity.kt:39-42. Debug only; StrongBox generation can take seconds. Run it off the main thread.

## Summary of Changes

ProbeActivity runs the probe on Dispatchers.Default from lifecycleScope and shows "Making the probe's keys. StrongBox can take a few seconds." until the report is ready.
