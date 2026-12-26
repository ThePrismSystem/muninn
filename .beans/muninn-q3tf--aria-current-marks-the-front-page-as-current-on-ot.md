---
# muninn-q3tf
title: aria-current marks the front page as current on other pages
status: completed
type: bug
priority: low
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:26:39Z
parent: muninn-eedx
---

GroupSwitch.astro:11 with method.astro:37, data.astro:41 and 404.astro:16.

## Summary of Changes

The method, data and 404 pages take their group switch from homeLinks, which links each group's front page and marks none current, so no group claims to be the page; a build test checks all three.
