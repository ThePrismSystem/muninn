---
# muninn-5vxd
title: A result that fails to decode for any reason is dropped quietly
status: todo
type: bug
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-9sx2
---

data/KnownEntries.kt:31-38 catches every IllegalArgumentException per entry. Drop an entry only for an unknown enum or type value; treat any other failure as bad data.
