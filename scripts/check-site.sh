#!/usr/bin/env bash
# The checks for site/. See scripts/lib/typescript-steps.sh for each step.
# The test step builds the site, so there is no separate build step.

# shellcheck source=lib/typescript-steps.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib/typescript-steps.sh"

typescript_main site "lint typecheck test quality" "$@"
