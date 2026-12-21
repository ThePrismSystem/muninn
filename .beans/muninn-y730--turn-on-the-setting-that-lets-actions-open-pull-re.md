---
# muninn-y730
title: Turn on the setting that lets Actions open pull requests
status: completed
type: task
priority: normal
created_at: 2026-12-21T18:24:42Z
updated_at: 2026-12-21T20:25:07Z
parent: muninn-ay3o
blocking:
  - muninn-dpfl
---

The nightly job that asks for requested players needs "Allow GitHub Actions to create and approve pull requests" in the repository's Actions settings. The owner decides. After it's on, run the nightly workflow with a held request in production and check the pull request it opens.

## Summary of Changes

Turned on 2026-12-21 with the owner's go-ahead. Workflows still get a read-only token unless they ask for more.
