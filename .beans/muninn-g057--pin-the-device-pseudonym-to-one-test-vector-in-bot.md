---
# muninn-g057
title: Pin the device pseudonym to one test vector in both languages
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:07:45Z
parent: muninn-59iu
---

api/src/crypto.ts:40 (WebCrypto) and scoring/src/publish.ts:43 (node:crypto) each derive it; hide-device takes the published pseudonym, so a drift would miss silently. One shared fixture checked by both.

## Summary of Changes

shared/src/testing.ts (exported as @muninn/shared/testing) holds three device keys with the pseudonyms sha256sum gives them. The Worker's pseudonymFor and scoring's devicePseudonym are each tested against all three, in place of one value pinned separately in each.
