---
# muninn-rnh9
title: The spec's repository standards have drifted
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:55:46Z
parent: muninn-t7z4
---

Spec:403-405. The link check is its own non-required links.yml, and CodeQL's languages changed.

## Summary of Changes

The spec's repository standards list the commit subject check in lint.yml and the link check in its own links.yml, which isn't required. Its CodeQL languages (java-kotlin, javascript-typescript and actions) match the workflow once #31 drops c-cpp.
