---
# muninn-a72d
title: The site and app word and show the same comparison differently
status: completed
type: bug
priority: normal
created_at: 2026-12-25T19:39:24Z
updated_at: 2026-12-26T02:02:12Z
parent: muninn-eedx
---

plural uses a plain space on the site and a no-break space in the app; the app's compare has no stutters a minute and prints n/a where the site hides the line; the meta line differs and the console games screen has none; top-run dates use the device zone instead of UTC; title order uses different collations; view.ts words unranked drivers differently from compare.ts.

## Summary of Changes

Counts join their noun with a no-break space on the site too, as in the app. The site's player and game notes use compare's unranked caption, which names the families a driver is built for, and read "Not ranked yet: K11MCH1 AdrenoTools drivers v26.1.0, needs 1 more device". The app's compare table gains a Stutters/min column and, like the site, shows no numbers for a player with no frame rate. The app's player, game, compare and console games screens carry the site's meta lines ("Splits against stock · Vulkan · N devices · updated ...", "Splits against stock in this game · Vulkan · updated ...", "Average fps with each player's best driver · Vulkan · updated ..."). Both sides sort titles with one rule, by letters without accents or case and then as written, through compareTitles and TITLE_ORDER. Dates stay in the device's zone in the app, since a static page can only print UTC; Format.kt says so.
