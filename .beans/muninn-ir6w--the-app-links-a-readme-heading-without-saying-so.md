---
# muninn-ir6w
title: The app links a README heading without saying so
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:57:15Z
parent: muninn-qg30
---

app/StatusMessage.kt:12 links README.md#what-muninn-sends. Note it above the heading.

## Summary of Changes

An HTML comment above README's What Muninn sends heading says the app links to it through PRIVACY_URL in StatusMessage.kt.
