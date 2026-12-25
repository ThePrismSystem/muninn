---
# muninn-j1ck
title: maintainerDevices needs device keys in a public file
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-e65w
---

scoring/config.json:8 takes raw device keys (HMACs) in a public repo while everything published uses pseudonyms. Store pseudonyms and compare devicePseudonym(session.deviceKey).
