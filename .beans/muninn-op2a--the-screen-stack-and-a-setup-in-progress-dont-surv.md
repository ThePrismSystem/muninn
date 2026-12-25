---
# muninn-op2a
title: The screen stack and a setup in progress don't survive process death
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T20:03:50Z
parent: muninn-9sx2
---

app/MuninnViewModel.kt:32 restores only the last player; SessionState.setup and the open picker in SetupScreen.kt:125 live in memory. A heavy emulator in front makes a kill likely mid-setup. Keep the stack and the setup in a SavedStateHandle and the open picker in rememberSaveable.

## Summary of Changes

MuninnViewModel keeps the screen stack and SessionViewModel keeps the setup, whether it's open and its kind in a SavedStateHandle; Screen and Setup became serializable. The setup's open picker is kept with rememberSaveable as a token, and a picker built from live data comes back as its list. On the emulator the top screen's saved state was never written: both ComposeViews had no id, so Compose registered them under one key and dropped the top screen's. The bottom screen's view now has its own id, and a kill with the player picker open brings back Record, the setup and the picker.
