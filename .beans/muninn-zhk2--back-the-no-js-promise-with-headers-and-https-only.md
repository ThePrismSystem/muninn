---
# muninn-zhk2
title: Back the no-JS promise with headers and https-only links
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:18:26Z
parent: muninn-eedx
---

site/public has no _headers. Add a CSP with script-src 'none', nosniff and a referrer policy, and make catalog and release URLs https only (shared/src/catalog/schema.ts:67,93).

## Summary of Changes

site/public/_headers gives every page a Content-Security-Policy with script-src 'none' (default-src 'none', styles and fonts from the site itself, no framing, no forms), X-Content-Type-Options: nosniff and Referrer-Policy: strict-origin-when-cross-origin; a build test checks it ships. The catalog schema takes only https links for releases and their packages, with a test for http, javascript: and ftp links.
