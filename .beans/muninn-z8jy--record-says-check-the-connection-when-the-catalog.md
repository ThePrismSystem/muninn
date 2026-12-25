---
# muninn-z8jy
title: Record says check the connection when the catalog needs a newer app
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:50:49Z
parent: muninn-9sx2
---

app/RecordHome.kt:17-28. catalogStatus maps every failure, NEWER_FORMAT included, to "Couldn't load the driver catalog… Check the connection". Reuse the results screens' failure copy so NEWER_FORMAT offers the update.

## Summary of Changes

catalogStatus gives each failure its own copy; NEWER_FORMAT offers the update and Record's status button opens the releases page for it.
