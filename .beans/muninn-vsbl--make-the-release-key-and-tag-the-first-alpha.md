---
# muninn-vsbl
title: Make the release key and tag the first alpha
status: todo
type: task
priority: high
tags:
  - android
  - ci
created_at: 2026-12-21T16:22:43Z
updated_at: 2026-12-21T20:34:29Z
parent: muninn-slzi
---

The release workflow is ready but has no key yet, and it hasn't run on GitHub.

- [x] Owner: make the release key and back it up. The key can't change after the first release, because Android ties the Android ID to it and a new key would give every Thor a new device key.
- [x] Owner: add the repository secrets `MUNINN_KEYSTORE_BASE64`, `MUNINN_KEYSTORE_PASSWORD`, `MUNINN_KEY_ALIAS` and `MUNINN_KEY_PASSWORD`
- [x] Commit `android/release-certificate.sha256`, which holds the certificate's SHA-256 as 64 lowercase hex digits. `keytool` prints it in capitals with colons, so convert it first.
- [ ] Tag `v0.1.0-alpha.1` on main and check that the release has the signed APK
