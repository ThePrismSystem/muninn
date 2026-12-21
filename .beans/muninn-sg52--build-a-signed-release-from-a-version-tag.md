---
# muninn-sg52
title: Build a signed release from a version tag
status: todo
type: task
priority: high
tags:
  - android
  - ci
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T15:37:05Z
parent: muninn-slzi
---

The spec says tagged `v*` releases build a signed APK in CI and attach it to a GitHub
Release, with the key in repository secrets. Today no workflow runs on tags, the app has no
release signing config, and `versionName` is 0.0.0.

- [ ] Release signing config that reads the keystore and passwords from the environment
- [ ] `versionName` and `versionCode` taken from the tag; the first tag is `v0.1.0-alpha.1`
- [ ] Workflow on `v*` tags that builds, signs and attaches the APK to a GitHub prerelease,
      with actions pinned to SHAs
- [ ] Owner: generate the release key, back it up and add it to the repository secrets.
      The key never changes after the first release: it scopes the Android ID, so a new key
      gives every Thor a new device key.
- [ ] Check the release tags ruleset lets the workflow run
