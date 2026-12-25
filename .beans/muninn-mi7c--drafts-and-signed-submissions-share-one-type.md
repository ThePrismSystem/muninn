---
# muninn-mi7c
title: Drafts and signed submissions share one type
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T22:38:14Z
parent: muninn-jls8
---

session/Start.kt:8-9, Submission.kt:91-120 store deviceKey and signedAt as "" in drafts; Setup.kt:22 UNREAD_STOCK is StockDriver(""). Give drafts their own type and model the unread stock driver as its own choice.

## Summary of Changes

TypedSubmission and RecordedSubmission are drafts with no deviceKey or signedAt; encodeSubmission(draft, deviceKey, signedAt) adds both after the id when a session is signed, and outbox files an earlier version stamped empty still read. The setup holds PickedDriver values: StockPick, whose version Start reads through withStockVersion's lambda, or a CustomDriver, in place of StockDriver("").
