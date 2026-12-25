---
# muninn-ei5c
title: Two registration comments say IP address where the code counts networks
status: todo
type: task
priority: low
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/devices.ts:16 and :51 say IP address; counting is by network (/64 for IPv6). :27 strips the ::ffff: prefix with no comment.
