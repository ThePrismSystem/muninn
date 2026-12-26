---
# muninn-fopm
title: Device keys and pseudonyms are both plain strings
status: completed
type: task
priority: normal
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:41:35Z
parent: muninn-mhjd
---

shared/src/fields.ts. Brand them so a key can't be published in place of a pseudonym.

## Summary of Changes

deviceKey and devicePseudonym are branded zod strings, exported with their DeviceKey and DevicePseudonym types, so a key can't stand in for a pseudonym. Scoring's devicePseudonym and the Worker's pseudonymFor take a DeviceKey and return a DevicePseudonym, PublicSession.device is a DevicePseudonym, and the aggregation keys devices by DeviceKey. The Worker parses keys and pseudonyms where it reads them from D1, and the test fixtures parse theirs. fields.test.ts checks the two types are distinct at compile time.
