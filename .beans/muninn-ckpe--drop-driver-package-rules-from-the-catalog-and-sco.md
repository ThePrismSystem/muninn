---
# muninn-ckpe
title: Drop driver package rules from the catalog and scoring
status: todo
type: task
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-glqt
---

packageRules, driverPackageSchema and each release's packages exist only for Bench downloads. Remove them from shared/, scoring's releases command, catalog/driver-sources.json, and the app's catalog model.
