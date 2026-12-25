---
# muninn-nv1s
title: Record's catalog never loads on a fresh install
status: completed
type: bug
priority: critical
created_at: 2026-12-25T19:39:21Z
updated_at: 2026-12-25T19:44:05Z
parent: muninn-9sx2
---

app/SessionViewModel.kt:156. Both view models refresh the shared LiveSource at launch. The results side wins the lock and writes the new ETags, so Record's refresh gets 304 → Unchanged and keeps the empty cache it read before queueing. Record shows "Loading the driver catalog" forever with no retry, and after every nightly Record runs on the previous catalog until the next launch.

Fix: LiveSource holds one StateFlow of the cached results, updated on every successful store, and both view models collect it. Test two view models on one LiveSource with an ETag-honouring fake fetcher.

## Summary of Changes

LiveSource keeps the newest parsed results in a StateFlow that every screen shares, and Unchanged carries the cached data. Record collects that flow, so it takes a catalog whichever screen fetched it, and the results screen no longer re-reads the cache on a 304. Tested with Record offline while the results screen fetches.
