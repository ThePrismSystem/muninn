---
# muninn-3x3b
title: busiestLayer compares layers over windows of different lengths
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T23:06:46Z
parent: muninn-i8nr
---

capture/FrameCapture.kt:46-51 reads the clock once after polling every layer. Count each layer against its own poll time.

## Summary of Changes

findLayer reads the clock after each layer's latency poll, and busiestLayer counts each layer's frames over the second before its own poll (LayerPoll), so a slow shell no longer shortens the window of the layers polled first.
