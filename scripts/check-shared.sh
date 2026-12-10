#!/usr/bin/env bash
# The checks for shared/. See scripts/lib/typescript-steps.sh for each step.
# shared/ is compiled by the packages that import it, so it has no build step.

# shellcheck source=lib/typescript-steps.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib/typescript-steps.sh"

typescript_main shared "lint typecheck test quality" "$@"
