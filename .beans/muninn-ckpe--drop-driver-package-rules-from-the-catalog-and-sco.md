---
# muninn-ckpe
title: Drop driver package rules from the catalog and scoring
status: completed
type: task
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:24:26Z
parent: muninn-glqt
---

packageRules, driverPackageSchema and each release's packages exist only for Bench downloads. Remove them from shared/, scoring's releases command, catalog/driver-sources.json, and the app's catalog model.

## Summary of Changes

Removed packageRuleSchema, driverPackageSchema and each release's packages from shared/, with the package rule checks in catalog validation. The releases command no longer reads GitHub's assets. Dropped packageRules from catalog/driver-sources.json and the site fixtures, the fixtures' release packages, and PackageRule and DriverPackage from the app's catalog model; the app ignores unknown keys, so catalogs published before this still load.
