---
# muninn-9pg3
title: Shortened result URLs lead to 404
status: completed
type: bug
priority: low
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:30:18Z
parent: muninn-eedx
---

`/adreno-740/` and `/<group>/<console>/` have no page. Redirect them.

## Summary of Changes

The build writes `dist/_redirects` from an Astro integration: /adreno-740 and /adreno-740/ go to the front page, and each scored console's address goes to its games list, each with and without its trailing slash. Unit tests cover the file and a build test checks every target page exists. wrangler dev parsed the 14 rules and answered each with a 301, and served the `_headers`.
