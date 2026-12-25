---
# muninn-zyih
title: A presses right after moving focus are dropped
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:49:38Z
parent: muninn-9sx2
---

ui/components/Focus.kt:44-51. rememberFocusable() builds a new Focusable, and so a new ConfirmPress, on every recomposition. Controls recompose during the 120 ms focus fade, so a key-down and key-up land on different instances and the click never fires.

Fix: remember the ConfirmPress for the life of the control, with a test that recomposes between KeyDown and KeyUp.

## Summary of Changes

rememberFocusable remembers its Focusable, and so its ConfirmPress, for the life of the control. The app has no Compose UI tests and adb can't send a press short enough to land between recompositions, so the fix rests on the code: animateFrame's reads recompose the caller on every frame of the fade. Checked on the emulator that A still presses controls.
