---
# muninn-rydh
title: The shell allowlist is described wrongly in three places
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:33:00Z
parent: muninn-i8nr
---

IShellService.aidl:3-4 names two commands; ShellService.kt:10-12's refusal leaves out the GPU reads; CLAUDE.md's list misses the cpufreq ls and the stock maxima. Point the comments at allowedCommand and fix CLAUDE.md.

## Summary of Changes

Pointed IShellService.aidl's comment and ShellService's refusal message at allowedCommand, and listed every command it accepts in CLAUDE.md: the cpufreq ls and the stock maxima were missing. CLAUDE.md's Record paragraph now covers Run anyway, the re-read as the capture starts and ends, the ClusterTune reinstall and a failed call keeping the grant.
