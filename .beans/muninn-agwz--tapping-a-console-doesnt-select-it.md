---
# muninn-agwz
title: Tapping a console doesn't select it
status: completed
type: bug
priority: high
tags:
  - android
created_at: 2026-12-21T17:11:57Z
updated_at: 2026-12-21T17:18:08Z
parent: muninn-kmka
---

On the consoles screen, a tap on a console moved focus to the first player of the console already selected, so an owner using touch could never change console. A tap should select the console, as moving to it with the D-pad does.

## Summary of Changes

A tap on another console now moves focus to it, which selects it. A tap on the selected console
goes to its players, as A does. Checked by touch on the emulator.
