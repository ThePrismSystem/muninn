---
# muninn-mwit
title: Name everything Muninn sends in the app's privacy lines
status: completed
type: task
priority: normal
tags:
  - android
created_at: 2026-12-21T16:20:49Z
updated_at: 2026-12-21T18:24:42Z
parent: muninn-slzi
---

The privacy lines in the app (`privacy_line` and `privacy_line_recorded`) leave out the game, the drivers, how each run looked, and the performance, fan and clock settings. They also don't say that accepted sessions are published under a pseudonym. The README lists all of it, so bring the two lines in step before the first alpha.

## Summary of Changes

The session summary now says that Muninn sends what's on the screen with the player's version, the
temperatures and the Thor's model, GPU, Android build and settings, that frame times stay private,
and that an accepted session is published under a pseudonym. A link opens the README's full list.
The notes moved under the table, where a controller can reach them.
