---
# muninn-jycj
title: nightly.yml hides a jq failure inside echo
status: completed
type: bug
priority: low
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:53:58Z
parent: muninn-t7z4
---

nightly.yml:79 echo "requested=$(jq ...)". Assign first, then echo.

## Summary of Changes

nightly.yml assigns jq's answer to a variable before echoing it, so a jq failure fails the step.
