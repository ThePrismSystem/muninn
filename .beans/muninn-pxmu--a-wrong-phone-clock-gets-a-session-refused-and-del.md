---
# muninn-pxmu
title: A wrong phone clock gets a session refused and deleted
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

submit/Sender.kt:47, SignedBody.kt:26. signedAt comes from the local clock and the app never compares it with the server's. More than 10 minutes off: 202, then intake refuses and deletes the file, and a re-send answers refused. Read the server's Date header and wait with the CLOCK reason when the offset is too large.
