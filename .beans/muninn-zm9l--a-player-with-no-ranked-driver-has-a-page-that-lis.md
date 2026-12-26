---
# muninn-zm9l
title: A player with no ranked driver has a page that lists none of its games
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T01:50:00Z
parent: muninn-eedx
---

site/src/pages/[group]/[console]/[player]/index.astro:97 hides the game table when no custom driver is ranked. List the games anyway.

## Summary of Changes

The player page shows the By game table whenever the player has games. With no ranked custom driver it has only the Game and Best columns, under the caption "No custom driver is ranked for this player yet, so no game shows a lead over stock." A build test checks that every such player's page links each of its games.
