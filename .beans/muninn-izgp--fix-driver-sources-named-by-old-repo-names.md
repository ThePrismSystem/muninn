---
# muninn-izgp
title: Fix driver sources named by old repo names
status: completed
type: task
priority: high
tags:
  - catalog
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:39:35Z
parent: muninn-whtc
---

PR #18 noted that `catalog/driver-sources.json` still names two renamed repositories by their
old names. Check every source against GitHub and update the names.

## Summary of Changes

Every repository in `catalog/driver-sources.json` already matches its current name on GitHub (checked 2026-12-21).
