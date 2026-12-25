---
# muninn-g057
title: Pin the device pseudonym to one test vector in both languages
status: todo
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-59iu
---

api/src/crypto.ts:40 (WebCrypto) and scoring/src/publish.ts:43 (node:crypto) each derive it; hide-device takes the published pseudonym, so a drift would miss silently. One shared fixture checked by both.
