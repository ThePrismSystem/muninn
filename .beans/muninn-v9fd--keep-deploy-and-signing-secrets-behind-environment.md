---
# muninn-v9fd
title: Keep deploy and signing secrets behind environments in the workflows
status: todo
type: task
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-t7z4
---

CLOUDFLARE_API_TOKEN and the MUNINN_KEY* signing secrets are repository secrets, readable from any branch. Give release.yml's signing job environment: release so the secrets can move there; the settings change itself is a maintainer step.
