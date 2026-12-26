---
# muninn-gy0a
title: Remove the Muninn Bench app and the bench contract
status: completed
type: task
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:21:10Z
parent: muninn-glqt
---

Delete android/bench (Kotlin, C++ renderer, CMake), android/bench-contract and the libadrenotools submodule, with their Gradle modules, scripts/validation-layer.sh and the NDK/CMake requirements.

## Summary of Changes

Deleted android/bench (its Kotlin, the C++ renderer and CMake), android/bench-contract, the libadrenotools submodule and .gitmodules, scripts/validation-layer.sh and android/.clang-format. Dropped the two Gradle modules, the Android library plugin only the contract used, the NDK pin and clang-format step in scripts/check-android.sh, and the .gitignore entries for CMake's folder and the validation layer.
