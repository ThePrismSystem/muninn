---
# muninn-3ord
title: App names with emoji tag characters get the whole session refused
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:00:55Z
parent: muninn-jls8
---

session/DeviceModel.kt:22-32 filters invisible characters per UTF-16 unit, so supplementary format characters pass; the server's label works per code point and refuses them. Filter by code point and share a labels fixture both sides check.

## Summary of Changes

publishable() drops control, format and unpaired surrogate code points, where it used to drop UTF-16 units, so emoji tag characters no longer reach the API, and its 100-unit cut never splits a surrogate pair. shared/fixtures/labels.json holds the cases: the app's test checks publishable() gives each sent value, and shared's test checks the label rule takes each one.
