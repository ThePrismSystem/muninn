---
# muninn-fgxm
title: Remove Bench from CI, the release build and coverage
status: completed
type: task
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T20:25:25Z
parent: muninn-glqt
---

check-android.sh, android.yml, codeql.yml's c-cpp entry, release.yml's submodule checkout, Kover's merged bound, codecov flags, and any Renovate rules that only cover Bench.

## Summary of Changes

Dropped the submodule checkouts from android.yml, codeql.yml and release.yml, CodeQL's c-cpp entry and its third_party ignore, the third_party exclusions in typos, markdownlint and prettier, Renovate's git-submodules manager, and analyze (c-cpp) from repo-standards.json's required checks. check-android.sh's clang-format step and the Kover merge of Bench's modules went with the modules. The live main ruleset still lists analyze (c-cpp) until the maintainer removes it.
