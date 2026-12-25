---
# muninn-negf
title: Move the deploy and signing secrets into environments
status: todo
type: task
priority: high
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-25T19:39:25Z
parent: muninn-zg2s
---

Set CLOUDFLARE_API_TOKEN in the staging and production environments, create a release environment limited to `v*` tags with the four `MUNINN_KEY*` secrets, then delete the repository-level copies. Needs the secret values.
