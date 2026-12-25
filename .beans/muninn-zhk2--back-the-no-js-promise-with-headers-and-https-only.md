---
# muninn-zhk2
title: Back the no-JS promise with headers and https-only links
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-25T19:39:25Z
parent: muninn-eedx
---

site/public has no _headers. Add a CSP with script-src 'none', nosniff and a referrer policy, and make catalog and release URLs https only (shared/src/catalog/schema.ts:67,93).
