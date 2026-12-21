---
# muninn-y730
title: Turn on the setting that lets Actions open pull requests
status: todo
type: task
created_at: 2026-12-21T18:24:42Z
updated_at: 2026-12-21T18:24:42Z
parent: muninn-ay3o
blocking:
  - muninn-dpfl
---

The nightly job that asks for requested players needs "Allow GitHub Actions to create and approve pull requests" in the repository's Actions settings. The owner decides. After it's on, run the nightly workflow with a held request in production and check the pull request it opens.
