---
# muninn-dpfl
title: Nightly job opens a PR for requested players
status: todo
type: feature
priority: high
tags:
  - scoring
  - ci
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T20:25:07Z
parent: muninn-ay3o
blocked_by:
  - muninn-u13u
---

The nightly job lists the held player requests and opens one pull request that adds draft
catalog entries for review: package name, app name, consoles, the versions seen and how many
owners asked. A pull request opened with `GITHUB_TOKEN` doesn't run CI, so this needs a
GitHub App or token from the owner, and the repository setting that lets Actions open pull
requests.

## What's built

The nightly publish job counts the held requests, and a second job, which has no access to the API,
opens one pull request with a draft catalog entry for each app. GitHub signs the commit. An app named
in an earlier pull request is never asked for again.

- [x] Turn on the repository setting (`muninn-y730`)
- [ ] Run the nightly workflow with a held request and check the pull request it opens
