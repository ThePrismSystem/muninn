---
# muninn-ag1y
title: Ko-fi link in the app's rail
status: completed
type: feature
priority: normal
created_at: 2026-12-23T03:31:56Z
updated_at: 2026-12-23T03:39:39Z
parent: muninn-slzi
---

The rail gets a Ko-fi item under Data that opens `https://ko-fi.com/theprismsystem` in the browser, drawn with Ko-fi's cup in the rail's muted tint.

- [x] Add the Ko-fi item under Data in the rail
- [x] Check it on the muninn-thor emulator: the D-pad reaches it, focus shows, and it opens the page

## Summary of Changes

The rail has a Ko-fi item under Data. Its icon is Ko-fi's cup from Simple Icons (CC0), solid and in the rail's muted tint. It never takes the indicator, and pressing it opens the page through the app's link helper. On the muninn-thor emulator, D-pad down from Data reaches it, focus draws the usual ring, and A opened the page in Chrome. DESIGN.md and its sidecar describe it.
