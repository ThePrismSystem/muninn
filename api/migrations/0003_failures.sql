-- What went wrong on each UTC day, with nothing about the requests: the Worker's own
-- errors, and uploads refused because the R2 budget was used up. The hourly check prints
-- them, and rows go after a week.

CREATE TABLE failures (
  kind TEXT NOT NULL CHECK (kind IN ('error', 'upload_refused')),
  day TEXT NOT NULL,
  count INTEGER NOT NULL,
  PRIMARY KEY (kind, day)
);
