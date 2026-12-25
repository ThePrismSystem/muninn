---
# muninn-awot
title: One typed session with a tiny frame rate stops the nightly publish
status: completed
type: bug
priority: high
created_at: 2026-12-25T19:39:22Z
updated_at: 2026-12-25T21:17:43Z
parent: muninn-e65w
---

scoring/src/rules.ts:231-247 accepts any typed fps above 0. A value like 1e-310 makes a driver's percent Infinity (results.ts:183), datasetSchema rejects it (publish.ts:113), and nothing publishes until the session is hidden. Refuse typed runs under 1 fps, floor the run score, and publish a non-finite percent as null.

## Summary of Changes

Each part of a run score (average and 1% low over the target) is floored at MIN_RUN_SCORE (0.001) once above 0, so every log ratio stays within about 6.9 and a percent can't reach Infinity, even from sessions accepted before the new rule. The hourly check and the app's typed entry refuse an average under 1 FPS other than a crash's 0. A test builds the dataset from a near-zero stock run. With the floor bounding every ratio, a separate non-finite guard on percent isn't needed.
