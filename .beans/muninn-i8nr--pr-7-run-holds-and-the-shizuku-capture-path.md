---
# muninn-i8nr
title: "PR 7: Run holds and the Shizuku capture path"
status: completed
type: epic
priority: high
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-26T01:42:00Z
parent: muninn-jx99
---

App fixes for runs that should be held, Shizuku failures that crash the app, and captures the server would refuse.

## Summary of Changes

Every finding in this epic is fixed on fix/capture-holds: run holds now cover settings Muninn can no longer read and settings that move during a capture; ClusterTune's grant survives failed calls but not a reinstall; the recorder's completeness check matches scoring's rules through a shared fixture; the shell service ends hung commands; and Debug info survives Shizuku dying mid-read.
