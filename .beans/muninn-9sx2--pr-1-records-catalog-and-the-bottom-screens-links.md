---
# muninn-9sx2
title: "PR 1: Record's catalog and the bottom screen's links"
status: completed
type: epic
priority: critical
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T20:11:49Z
parent: muninn-jx99
---

The two critical app bugs from the audit and the results-side fixes around them.

## Summary of Changes

Record and the results screens now share one LiveSource stream, so Record always has the newest catalog. Bottom-screen links open through the activity, a control's A press survives recomposition, a too-new catalog offers the update, a refresh keeps Record and Debug info open and refocuses a dropped driver, the dataset and catalog are written as a pair, unknown values drop only their own results, launch checks for a saved session without decoding it, and the screens and the setup come back after process death.
