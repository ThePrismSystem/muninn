---
# muninn-0tu1
title: Clear the domutils advisories that fail pnpm audit
status: completed
type: bug
created_at: 2026-12-23T03:47:58Z
updated_at: 2026-12-23T03:47:58Z
parent: muninn-slzi
---

Six new advisories against domutils 4.0.2 and below (two high, four moderate) fail `pnpm audit`, so every TypeScript lint job fails. domutils comes in through css-select, under the site's node-html-parser and under Astro's svgo.

- [x] Move node-html-parser to 9.0.22, which uses css-select 7 and a fixed domutils
- [x] Override domutils to 4.1.2 for svgo's css-select 6

## Summary of Changes

node-html-parser is at 9.0.22, and `pnpm-workspace.yaml` overrides domutils to 4.1.2, with a note to remove it once svgo ships with css-select 7. `pnpm audit` finds nothing, and every TypeScript part's checks pass.
