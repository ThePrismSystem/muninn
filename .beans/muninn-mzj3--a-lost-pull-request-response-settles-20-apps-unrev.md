---
# muninn-mzj3
title: A lost pull-request response settles 20 apps unreviewed
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:46:15Z
parent: muninn-e65w
---

scoring/src/propose.ts:363-366 deletes the branch when POST /pulls fails, which closes a PR that was created, and closed bot PRs count as settled. Look for a PR on the branch before cleaning up.

## Summary of Changes

When committing or opening the pull request fails, propose first asks GitHub for a pull request on its branch. If one is there (the answer to POST /pulls was lost), it reports that pull request as opened. It deletes the branch only when GitHub says there's none, and keeps it when it can't tell.
