---
# muninn-dpa5
title: ProbeActivity generates keys on the main thread
status: todo
type: bug
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

android/app/src/debug/.../attestation/ProbeActivity.kt:39-42. Debug only; StrongBox generation can take seconds. Run it off the main thread.
