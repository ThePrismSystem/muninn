---
# muninn-j1ck
title: maintainerDevices needs device keys in a public file
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:33:37Z
parent: muninn-e65w
---

scoring/config.json:8 takes raw device keys (HMACs) in a public repo while everything published uses pseudonyms. Store pseudonyms and compare devicePseudonym(session.deviceKey).

## Summary of Changes

scoring/config.json's maintainerDevices now holds pseudonyms (the config schema refuses a 64-hex key), the dataset publishes the config as it is, and scoring hashes each session's key to check it against them.
