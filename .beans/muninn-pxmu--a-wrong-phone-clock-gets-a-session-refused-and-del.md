---
# muninn-pxmu
title: A wrong phone clock gets a session refused and deleted
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:28:42Z
parent: muninn-jls8
---

submit/Sender.kt:47, SignedBody.kt:26. signedAt comes from the local clock and the app never compares it with the server's. More than 10 minutes off: 202, then intake refuses and deletes the file, and a re-send answers refused. Read the server's Date header and wait with the CLOCK reason when the offset is too large.

## Summary of Changes

ApiClient reads the Date header of every answer and keeps how far the server's clock is from the phone's. Before it signs, Sender compares that offset with 9 minutes (the API allows 10), and when the server hasn't answered yet it asks about the session first to learn its time. Too far off, the session waits with the CLOCK reason, so it's never uploaded with a signedAt the hourly check would refuse.
