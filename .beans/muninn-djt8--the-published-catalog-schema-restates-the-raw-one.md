---
# muninn-djt8
title: The published catalog schema restates the raw one
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:54:35Z
parent: muninn-mhjd
---

shared/src/catalog/schema.ts:119-145. Derive it, and the CatalogGame type, from the raw schema.

## Summary of Changes

publishedCatalogSchema is the raw catalog schema without its games map, extended with generatedAt, a games list and releases; CatalogGame is inferred from the game schema with its console. A test checks the derived schema still refuses fields it doesn't know.
