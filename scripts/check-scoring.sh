#!/usr/bin/env bash
# The checks for scoring/. See scripts/lib/typescript-steps.sh for each step.
# scoring/ runs its TypeScript through tsx, so it has no build step.

# shellcheck source=lib/typescript-steps.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib/typescript-steps.sh"

typescript_main scoring "lint typecheck test quality" "$@"
