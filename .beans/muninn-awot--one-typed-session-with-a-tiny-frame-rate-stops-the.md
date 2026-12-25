---
# muninn-awot
title: One typed session with a tiny frame rate stops the nightly publish
status: todo
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T19:39:22Z
parent: muninn-e65w
---

scoring/src/rules.ts:231-247 accepts any typed fps above 0. A value like 1e-310 makes a driver's percent Infinity (results.ts:183), datasetSchema rejects it (publish.ts:113), and nothing publishes until the session is hidden. Refuse typed runs under 1 fps, floor the run score, and publish a non-finite percent as null.
