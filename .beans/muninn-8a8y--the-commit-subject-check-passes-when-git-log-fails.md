---
# muninn-8a8y
title: The commit-subject check passes when git log fails
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T21:53:32Z
parent: muninn-t7z4
---

scripts/check-base.sh:109-111 reads git log through process substitution, which set -e doesn't see. Capture it first and fail on error.

## Summary of Changes

check-base.sh commits reads git log into a variable first and fails naming the range when it can't, where process substitution used to hide the failure and pass. An empty range still passes.
