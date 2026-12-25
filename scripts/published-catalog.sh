#!/usr/bin/env bash
# Writes the catalog.json the site last published to the file it names, for the jobs that
# check sessions against the releases the app offered:
#
#   scripts/published-catalog.sh "$RUNNER_TEMP/published.json"
#
# Before the first publish the site answers 404, and the file lists no releases. Any other
# failure stops the job, so no check runs without the releases the site listed.
set -euo pipefail

out="${1:?usage: scripts/published-catalog.sh <out file>}"
# The site's address, as site/astro.config.ts gives it.
url="https://muninn-thor.theprismsystem965.workers.dev/data/catalog.json"

status="$(curl --silent --show-error --retry 3 --output "$out" --write-out '%{http_code}' "$url")"
case "$status" in
  200) ;;
  404) echo '{"releases":{}}' >"$out" ;;
  *)
    echo "Couldn't read $url: HTTP $status" >&2
    exit 1
    ;;
esac
