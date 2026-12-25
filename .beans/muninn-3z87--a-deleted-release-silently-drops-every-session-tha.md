---
# muninn-3z87
title: A deleted release silently drops every session that used it
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-e65w
---

scoring/src/publish.ts:139 drops whole sessions whose release GitHub no longer lists, stock runs included; the only trace is a stdout line, and intake never checks releases, so the owner was told it counted. Keep releases once seen, drop only runs with unknown releases, refuse unknown releases at intake, and fail loudly when sessions are left out.
