---
# muninn-3x3b
title: busiestLayer compares layers over windows of different lengths
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-25T19:39:24Z
parent: muninn-i8nr
---

capture/FrameCapture.kt:46-51 reads the clock once after polling every layer. Count each layer against its own poll time.
