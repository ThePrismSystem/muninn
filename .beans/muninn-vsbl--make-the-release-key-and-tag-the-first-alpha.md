---
# muninn-vsbl
title: Make the release key and tag the first alpha
status: completed
type: task
priority: high
tags:
  - android
  - ci
created_at: 2026-12-21T16:22:43Z
updated_at: 2026-12-21T20:45:04Z
parent: muninn-slzi
---

The release workflow is ready but has no key yet, and it hasn't run on GitHub.

- [x] Owner: make the release key and back it up. The key can't change after the first release, because Android ties the Android ID to it and a new key would give every Thor a new device key.
- [x] Owner: add the repository secrets `MUNINN_KEYSTORE_BASE64`, `MUNINN_KEYSTORE_PASSWORD`, `MUNINN_KEY_ALIAS` and `MUNINN_KEY_PASSWORD`
- [x] Commit `android/release-certificate.sha256`, which holds the certificate's SHA-256 as 64 lowercase hex digits. `keytool` prints it in capitals with colons, so convert it first.
- [x] Tag `v0.1.0-alpha.1` on main and check that the release has the signed APK

## Summary of Changes

The owner made the key and saved the four secrets on 2026-12-21, and #27 recorded the certificate's
fingerprint. The signed tag `v0.1.0-alpha.1` on 92e9627 ran the release workflow for the first time,
and both jobs passed. The prerelease has `muninn-0.1.0-alpha.1.apk` and its checksum. The download
matches the checksum, is signed with the recorded certificate (APK signature scheme v3), and has
version 0.1.0-alpha.1, code 100001, the package `io.github.theprismsystem.muninn` and no sample data.
