---
# muninn-s5br
title: A release tag no session may name can reach the catalog
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-e65w
---

shared/src/catalog/schema.ts:89 allows any text as a tag; a session's release must be a label (1-100 characters, no control or format characters). Make tags labels and drop releases that aren't, with a warning in the releases command.
