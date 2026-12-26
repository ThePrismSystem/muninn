---
# muninn-dz95
title: Renovate automerges tools that run with deploy tokens
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:54:39Z
parent: muninn-t7z4
---

renovate.json:103-111 automerges non-major devDependencies, wrangler and tsx included. Turn automerge off for them.

## Summary of Changes

A Renovate rule after the development tools group turns automerge off for wrangler and tsx, in a group of their own, since they run with the deploy, API and GitHub tokens.
