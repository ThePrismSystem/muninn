---
# muninn-yzoy
title: The recorder calls a capture complete that the server would refuse
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T23:05:05Z
parent: muninn-i8nr
---

capture/FrameRecorder.kt:25-27 keeps repeated present times; RunCapture.kt:37 checks coverage but not strict order or the 121.2 fps cap. Share a recorded-captures fixture with scoring's rules and make complete() pass it.

## Summary of Changes

FrameRecorder keeps a present time repeated within one poll only once. complete() now asks meetsCaptureRules, which checks what scoring checks: frame times only go forward, span the minute, and average at most 121.2 fps. shared/fixtures/recorded-captures.json holds 14 captures with scoring's verdict, and both scoring's rules tests and the app's CaptureRulesTest check every one.
