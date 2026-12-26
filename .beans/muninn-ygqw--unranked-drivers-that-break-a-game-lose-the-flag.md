---
# muninn-ygqw
title: Unranked drivers that break a game lose the flag
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T02:16:10Z
parent: muninn-eedx
---

site/src/lib/view.ts:286-296 keeps only label and reason; the app's UnrankedRow likewise. Show the flag.

## Summary of Changes

Unranked drivers keep their glitch flag. The site's notes carry a flag ("Crashes or breaks N games" on the player page, "Crashes or breaks this game" on the game page), shown with GlitchFlag in a new UnrankedNote component both pages use. The app's UnrankedRow carries the same flag and its row shows GlitchFlag. glitchFlag on each side also gives the ranked rows' flag, and DriverStanding is now sealed so the Kotlin when needs no else.
