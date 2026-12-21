---
# muninn-yfhl
title: List the maintainer's Thor in the scoring config
status: todo
type: task
priority: high
tags:
  - scoring
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:37:05Z
parent: muninn-8m51
blocked_by:
  - muninn-5dvi
---

`maintainerDevices` in `scoring/config.json` is empty, so the owner's runs stay hidden until
three devices have them. Add the production pseudonym of the release build's device, from
the export after its first session.
