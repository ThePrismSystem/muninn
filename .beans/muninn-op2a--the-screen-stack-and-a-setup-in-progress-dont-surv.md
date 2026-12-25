---
# muninn-op2a
title: The screen stack and a setup in progress don't survive process death
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:39:21Z
parent: muninn-9sx2
---

app/MuninnViewModel.kt:32 restores only the last player; SessionState.setup and the open picker in SetupScreen.kt:125 live in memory. A heavy emulator in front makes a kill likely mid-setup. Keep the stack and the setup in a SavedStateHandle and the open picker in rememberSaveable.
