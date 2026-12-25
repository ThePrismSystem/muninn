---
# muninn-8a8y
title: The commit-subject check passes when git log fails
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T19:39:23Z
parent: muninn-t7z4
---

scripts/check-base.sh:109-111 reads git log through process substitution, which set -e doesn't see. Capture it first and fail on error.
