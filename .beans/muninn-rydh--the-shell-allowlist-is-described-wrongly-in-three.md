---
# muninn-rydh
title: The shell allowlist is described wrongly in three places
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

IShellService.aidl:3-4 names two commands; ShellService.kt:10-12's refusal leaves out the GPU reads; CLAUDE.md's list misses the cpufreq ls and the stock maxima. Point the comments at allowedCommand and fix CLAUDE.md.
