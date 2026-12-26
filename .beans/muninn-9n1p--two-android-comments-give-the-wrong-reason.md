---
# muninn-9n1p
title: Two Android comments give the wrong reason
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:39:56Z
parent: muninn-i8nr
---

debug SampleSources.kt:8-9 says AGP 9 has no BuildConfig; data_extraction_rules.xml:2 says the attested key, but the signing key isn't attested.

## Summary of Changes

The debug SampleSources comment now says each build type has its own copy because release builds carry no sample, and the backup rules name the signing key in the keystore in place of an attested key.
