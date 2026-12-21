---
# muninn-sg52
title: Build a signed release from a version tag
status: completed
type: task
priority: high
tags:
  - android
  - ci
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T16:22:43Z
parent: muninn-slzi
---

The spec says tagged `v*` releases build a signed APK in CI and attach it to a GitHub
Release, with the key in repository secrets. Today no workflow runs on tags, the app has no
release signing config, and `versionName` is 0.0.0.

- [x] A signing job that holds the key and never runs Gradle
- [x] `versionName` and `versionCode` taken from the tag; the first tag is `v0.1.0-alpha.1`
- [x] Workflow on `v*` tags that builds, signs and attaches the APK to a GitHub prerelease,
      with actions pinned to SHAs
- [x] Check the release tags ruleset lets the workflow run

## Summary of Changes

`release.yml` builds, signs and publishes an APK for each version tag, and `scripts/release-version.sh` reads the version from the tag. The signing steps pass locally with a throwaway key. The owner's key, the secrets and the first tag are in muninn-vsbl.
