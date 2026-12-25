---
# muninn-3z87
title: A deleted release silently drops every session that used it
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:31:21Z
parent: muninn-e65w
---

scoring/src/publish.ts:139 drops whole sessions whose release GitHub no longer lists, stock runs included; the only trace is a stdout line, and intake never checks releases, so the owner was told it counted. Keep releases once seen, drop only runs with unknown releases, refuse unknown releases at intake, and fail loudly when sessions are left out.

## Summary of Changes

scripts/published-catalog.sh reads the site's live catalog.json for nightly and the hourly check. score releases --published keeps every release it lists that GitHub no longer does, so a deleted release keeps its sessions. score intake --published refuses a custom run whose release the site never listed, the only ones the app offers. build now leaves out only the runs with an unknown release (and a session with none left), writes every file, then fails naming the sessions, and nightly's continue-on-error build step lets the site publish while a new left-out job fails the run.
