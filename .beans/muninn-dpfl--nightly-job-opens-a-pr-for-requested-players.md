---
# muninn-dpfl
title: Nightly job opens a PR for requested players
status: in-progress
type: feature
priority: high
tags:
  - scoring
  - ci
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T18:04:46Z
parent: muninn-ay3o
blocked_by:
  - muninn-u13u
---

The nightly job lists the held player requests and opens one pull request that adds draft
catalog entries for review: package name, app name, consoles, the versions seen and how many
owners asked. A pull request opened with `GITHUB_TOKEN` doesn't run CI, so this needs a
GitHub App or token from the owner, and the repository setting that lets Actions open pull
requests.
