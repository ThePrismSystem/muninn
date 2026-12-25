---
# muninn-tqcv
title: No signature made on Android is ever checked by the server code
status: todo
type: task
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-jls8
---

api/src/crypto.ts:82 is tested only with the test's own DER encoder. Commit a fixture signed with the JDK signer and verify it in the API's tests and the app's.
