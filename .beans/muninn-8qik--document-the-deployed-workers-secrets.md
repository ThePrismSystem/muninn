---
# muninn-8qik
title: Document the deployed Worker's secrets
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:11:41Z
parent: muninn-59iu
---

api/README.md covers only .dev.vars. List DEVICE_KEY_SECRET, IP_HASH_SECRET and the three tokens per environment, where each lives, and which GitHub secrets must match them.

## Summary of Changes

api/README.md has a Deployed secrets section: the five Worker secrets per environment and how to set them, what changing each one does, which GitHub environment secret each token must match, and where MUNINN_API_URL and the Cloudflare credentials live.
