---
# muninn-u13u
title: Record an app that isn't in the catalog
status: in-progress
type: feature
priority: high
tags:
  - android
  - api
  - scoring
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T17:53:04Z
parent: muninn-ay3o
blocked_by:
  - muninn-loz1
---

Record's player picker gains Other app, which lists the launchable apps that carry the
driver libraries. The owner picks the console, and the games come from its list. The
session is sent with the app's package name, app name and version and the library
evidence, and the server holds it as a player request, unscored. Once the player is in
the catalog, its held sessions are scored.
