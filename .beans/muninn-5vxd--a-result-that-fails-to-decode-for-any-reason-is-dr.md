---
# muninn-5vxd
title: A result that fails to decode for any reason is dropped quietly
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:55:04Z
parent: muninn-9sx2
---

data/KnownEntries.kt:31-38 catches every IllegalArgumentException per entry. Drop an entry only for an unknown enum or type value; treat any other failure as bad data.

## Summary of Changes

KnownEntries drops an entry only when kotlinx.serialization reports an enum value or subtype it doesn't know; a missing field or a wrong type now fails the file as bad data. Tests pin both kinds, so a library update that rewords its messages fails them.
