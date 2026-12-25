---
# muninn-v9fd
title: Keep deploy and signing secrets behind environments in the workflows
status: completed
type: task
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:52:22Z
parent: muninn-t7z4
---

CLOUDFLARE_API_TOKEN and the MUNINN_KEY* signing secrets are repository secrets, readable from any branch. Give release.yml's signing job environment: release so the secrets can move there; the settings change itself is a maintainer step.

## Summary of Changes

release.yml's signing job runs in a release environment, so the `MUNINN_KEY*` secrets can move there behind a `v*` tag rule; every job that reads `CLOUDFLARE_API_TOKEN` already runs in staging or production. api/README, CLAUDE.md and the spec say where each secret belongs. Moving the values is the maintainer step in muninn-negf.
