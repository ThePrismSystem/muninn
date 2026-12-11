#!/usr/bin/env bash
# The checks for api/. See scripts/lib/typescript-steps.sh for each step.

set -euo pipefail

# shellcheck source=lib/typescript-steps.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib/typescript-steps.sh"

typescript_main api "lint typecheck test quality" "$@"
