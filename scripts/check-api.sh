#!/usr/bin/env bash
# The checks for api/. See scripts/lib/typescript-steps.sh for each step.
# Type-aware ESLint, tsc and knip all read src/generated/bundle.json, which
# `pnpm bundle` writes from the catalog, so every step writes it first.

set -euo pipefail

# shellcheck source=lib/typescript-steps.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib/typescript-steps.sh"

case "${1:-}" in
  "" | -h | --help) ;;
  *) pnpm --filter ./api bundle ;;
esac

typescript_main api "lint typecheck test quality" "$@"
