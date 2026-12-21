---
# muninn-loz1
title: "Spike: check the driver library test on the Thor"
status: completed
type: task
priority: high
tags:
  - android
created_at: 2026-12-21T15:37:05Z
updated_at: 2026-12-21T17:46:16Z
parent: muninn-ay3o
---

An app that can switch drivers ships libadrenotools' hook libraries (`libhook_impl.so`,
`libmain_hook.so` and the others) in its APK, and Muninn can list an installed APK's files
without Shizuku. Check on the Thor that the test picks out every installed player and
leaves ordinary apps out, split APKs included. Throwaway code.

## Summary of Changes

The test holds on the maintainer's Thor (2026-12-21, 84 apps with a launcher icon). An app counts
when an APK of its holds `libhook_impl.so` or `libmain_hook.so`; every hit had both.

- 14 of the 15 installed catalog players that load custom drivers pass. aPS3e doesn't: it loads
  drivers without libadrenotools. It's in the catalog already.
- The 4 installed catalog players that can't load custom drivers fail it, as they should. One of
  them ships `libadrenotools.so` without the hooks, so that name alone proves nothing.
- None of the 48 other ordinary apps pass.
- 17 apps outside the catalog pass: players, forks of players, PC launchers, a game port and one
  frontend with emulators built in. So the owner still picks the app, and a person reviews it.
- Muninn's own user can list the files in the APKs without Shizuku. 13 installed apps keep their
  native code in a split APK, so the test has to read those too.
