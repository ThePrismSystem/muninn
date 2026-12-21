---
# muninn-5dvi
title: Run the release build on the Thor
status: todo
type: task
priority: high
tags:
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T16:22:43Z
parent: muninn-slzi
blocked_by:
  - muninn-sg52
  - muninn-vsbl
---

The minified release build has never run on a device. R8 can strip or rename code that
works in debug builds; the Shizuku service, for one, starts by its class name.

- [ ] Install the release APK on the Thor
- [ ] Start a recorded session, record a run and send it
- [ ] The session reaches production and shows in Results after the nightly job
