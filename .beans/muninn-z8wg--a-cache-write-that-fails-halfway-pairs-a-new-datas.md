---
# muninn-z8wg
title: A cache write that fails halfway pairs a new dataset with the old catalog
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-9sx2
---

data/LiveSource.kt:134-142. recordCheck swallows the IOException after the dataset write may have succeeded. Write both files before either replaces the cache, so the pair always matches.
