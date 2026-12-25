---
# muninn-yzoy
title: The recorder calls a capture complete that the server would refuse
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

capture/FrameRecorder.kt:25-27 keeps repeated present times; RunCapture.kt:37 checks coverage but not strict order or the 121.2 fps cap. Share a recorded-captures fixture with scoring's rules and make complete() pass it.
