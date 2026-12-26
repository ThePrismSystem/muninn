---
# muninn-8dur
title: CLAUDE.md leaves out how propose is run
status: completed
type: task
priority: low
created_at: 2026-12-25T19:39:25Z
updated_at: 2026-12-26T02:57:15Z
parent: muninn-qg30
---

It needs GITHUB_TOKEN passed in, and opens nothing while an earlier bot PR is open (propose.ts:202).

## Summary of Changes

CLAUDE.md says propose needs GITHUB_TOKEN, which nightly.yml passes in, and opens nothing while one of its earlier pull requests is open.
