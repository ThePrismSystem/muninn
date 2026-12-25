---
# muninn-s5br
title: A release tag no session may name can reach the catalog
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:44:46Z
parent: muninn-e65w
---

shared/src/catalog/schema.ts:89 allows any text as a tag; a session's release must be a label (1-100 characters, no control or format characters). Make tags labels and drop releases that aren't, with a warning in the releases command.

## Summary of Changes

releaseSchema's tag is now a label, the rule a session's release must pass. Discovery skips a GitHub release whose tag isn't one and tells score releases, which prints the source and the tag (JSON-escaped) to stderr. All 413 tags in the live catalog pass.
