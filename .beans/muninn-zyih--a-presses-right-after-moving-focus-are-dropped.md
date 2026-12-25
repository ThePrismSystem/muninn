---
# muninn-zyih
title: A presses right after moving focus are dropped
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:39:21Z
parent: muninn-9sx2
---

ui/components/Focus.kt:44-51. rememberFocusable() builds a new Focusable, and so a new ConfirmPress, on every recomposition. Controls recompose during the 120 ms focus fade, so a key-down and key-up land on different instances and the click never fires.

Fix: remember the ConfirmPress for the life of the control, with a test that recomposes between KeyDown and KeyUp.
