---
# muninn-e0we
title: The ClusterTune grant survives reinstalling ClusterTune
status: completed
type: bug
priority: low
tags:
  - android
created_at: 2026-12-21T15:37:19Z
updated_at: 2026-12-25T23:00:41Z
parent: muninn-i8nr
---

A reinstalled copy is called, and prompts, without a new press. From #17.

## Summary of Changes

The grant records ClusterTune's first install time when it let Muninn in, in place of a flag. A reinstalled ClusterTune has another time, so Muninn reads it as not asked and calls it only when the owner presses Use ClusterTune again.
