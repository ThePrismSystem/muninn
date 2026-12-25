---
# muninn-xfvl
title: A session refused as lost or missing on the server can't be acted on
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

scoring/src/intake.ts:33-36 tells the owner to send it again under a new id, which the app can't do; submit/Outbox.kt:85 ignores a not_found status, so it reads Sent forever. Offer send again under a new id, and treat not_found as final.
