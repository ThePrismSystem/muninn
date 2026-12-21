---
# muninn-sg52
title: Build a signed release from a version tag
status: in-progress
type: task
priority: high
tags:
  - android
  - ci
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:48:23Z
parent: muninn-slzi
---

The spec says tagged `v*` releases build a signed APK in CI and attach it to a GitHub
Release, with the key in repository secrets. Today no workflow runs on tags, the app has no
release signing config, and `versionName` is 0.0.0.

- [x] A signing job that holds the key and never runs Gradle
- [x] `versionName` and `versionCode` taken from the tag; the first tag is `v0.1.0-alpha.1`
- [x] Workflow on `v*` tags that builds, signs and attaches the APK to a GitHub prerelease,
      with actions pinned to SHAs
- [ ] Owner: make the release key and back it up. The key can't change after the first release,
      because Android ties the Android ID to it and a new key would give every Thor a new device
      key.
- [ ] Owner: add the repository secrets `MUNINN_KEYSTORE_BASE64`, `MUNINN_KEYSTORE_PASSWORD`,
      `MUNINN_KEY_ALIAS` and `MUNINN_KEY_PASSWORD`
- [ ] Commit `android/release-certificate.sha256`, which holds the certificate's SHA-256 as 64
      lowercase hex digits. `keytool` prints it in capitals with colons, so convert it first.
- [x] Check the release tags ruleset lets the workflow run
