---
# muninn-mzj3
title: A lost pull-request response settles 20 apps unreviewed
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-e65w
---

scoring/src/propose.ts:363-366 deletes the branch when POST /pulls fails, which closes a PR that was created, and closed bot PRs count as settled. Look for a PR on the branch before cleaning up.
