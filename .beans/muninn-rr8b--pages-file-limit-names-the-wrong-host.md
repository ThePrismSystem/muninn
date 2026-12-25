---
# muninn-rr8b
title: PAGES_FILE_LIMIT names the wrong host
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:48:11Z
parent: muninn-e65w
---

scoring/src/cli.ts:93-94. The site is Workers static assets, not Pages. Rename it ASSET_FILE_LIMIT.

## Summary of Changes

PAGES_FILE_LIMIT is now ASSET_FILE_LIMIT, and its comment names Workers static assets, which serve the site.
