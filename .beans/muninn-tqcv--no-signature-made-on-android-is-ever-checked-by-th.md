---
# muninn-tqcv
title: No signature made on Android is ever checked by the server code
status: completed
type: task
priority: high
created_at: 2026-12-25T19:39:23Z
updated_at: 2026-12-25T22:32:08Z
parent: muninn-jls8
---

api/src/crypto.ts:82 is tested only with the test's own DER encoder. Commit a fixture signed with the JDK signer and verify it in the API's tests and the app's.

## Summary of Changes

shared/fixtures/jdk-signatures.json holds a P-256 public key, a body and five SHA256withECDSA signatures the JDK made, one for each DER shape of r and s (32 or 33 bytes each, and one shorter). The API's crypto tests verify each with verifySignature and refuse each on a changed body. The app's JdkSignaturesTest verifies them with the JDK, the algorithm KeystoreSigner uses. No private key is committed.
