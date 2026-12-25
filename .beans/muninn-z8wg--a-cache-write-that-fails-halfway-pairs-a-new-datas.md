---
# muninn-z8wg
title: A cache write that fails halfway pairs a new dataset with the old catalog
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:53:24Z
parent: muninn-9sx2
---

data/LiveSource.kt:134-142. recordCheck swallows the IOException after the dataset write may have succeeded. Write both files before either replaces the cache, so the pair always matches.

## Summary of Changes

AtomicFiles.replaceAll writes every temporary file before any rename, and LiveSource writes the dataset, catalog and their ETags through it, so a failed write leaves the cached pair as it was. Tested with a directory in the catalog's temporary path, which fails the write even as root.
