---
# muninn-mh1a
title: Thor run of the scene benchmark and the Peanuts profile check
status: todo
type: task
priority: normal
tags:
  - bench
created_at: 2026-12-21T15:37:06Z
updated_at: 2026-12-21T15:37:06Z
parent: muninn-oaxe
---

- [ ] Scene benchmark (#21): stock and every package that loads measure without a crash; the
      two stock visits' first passes agree within 10% on stutters a minute; note any clock
      range or throttling
- [ ] Peanuts profile (#22): a validation layer pass on the Thor's own driver for what the
      emulator can't run: dynamic rendering, synchronization2 barriers, push descriptors,
      pipeline libraries, dynamic vertex input, the full texture set, a timeline with the
      present copy, the host-signalled timeline, Home during a first pass with background
      pipelines off, and a screenshot with dynamic state on
- [ ] The owner's Sonic x Shadow Generations run, compared with the spec's mark
