---
# muninn-jycj
title: nightly.yml hides a jq failure inside echo
status: todo
type: bug
priority: low
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-t7z4
---

nightly.yml:79 echo "requested=$(jq ...)". Assign first, then echo.
