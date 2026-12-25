---
# muninn-g69p
title: A refresh that drops a result also closes Record and Debug info
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:39:21Z
parent: muninn-9sx2
---

app/Navigation.kt:41-46 keeps only Data or Device on top when it rebuilds the stack. Give Screen one property for screens that don't read results, shared with RailNavigation.kt:6 and MuninnApp.kt:122, and keep every such screen on top.
