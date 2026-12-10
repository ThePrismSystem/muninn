#!/usr/bin/env bash
# The TypeScript checks for one workspace package. Each part's
# scripts/check-<part>.sh sources this file and calls typescript_main with its
# folder and the steps it has. Each CI job runs one step; run `all` locally
# before pushing. Needs `pnpm install` first.

typescript_usage() {
  local steps="$1"
  cat <<USAGE
Usage: $0 <step>

Steps for this part: $steps all

  lint        Prettier over the repo, ESLint on this part with zero warnings,
              and pnpm audit
  typecheck   tsc over the part's source and tooling files
  test        Tests with coverage, failing under 80% (see vitest.config.ts)
  quality     knip for unused code and dependencies, cspell
  build       The production build
  all         Every step this part has

Set SKIP_AUDIT=1 to leave out pnpm audit when an advisory has no fix yet.
USAGE
}

step_lint() {
  pnpm format
  pnpm --filter "./$1" lint
  if [[ "${SKIP_AUDIT:-}" != "1" ]]; then
    pnpm audit --audit-level moderate
  fi
}

step_typecheck() {
  pnpm --filter "./$1" typecheck
}

# A part with integration tests keeps them out of the coverage run through a
# test:unit:coverage script; otherwise test:coverage runs everything.
step_test() {
  if node -e 'process.exit(require(process.argv[1]).scripts["test:unit:coverage"] ? 0 : 1)' "$PWD/$1/package.json"; then
    pnpm --filter "./$1" test:unit:coverage
  else
    pnpm --filter "./$1" test:coverage
  fi
}

step_quality() {
  pnpm knip --workspace "$1"
  pnpm --filter "./$1" spell
}

step_build() {
  pnpm --filter "./$1" build
}

typescript_main() {
  set -euo pipefail
  local dir="$1" steps="$2" step="${3:-}"
  case "$step" in
    -h | --help)
      typescript_usage "$steps"
      return 0
      ;;
    all)
      local name
      for name in $steps; do
        echo "-- $name"
        "step_$name" "$dir"
      done
      ;;
    *)
      if [[ -z "$step" || " $steps " != *" $step "* ]]; then
        typescript_usage "$steps" >&2
        exit 2
      fi
      "step_$step" "$dir"
      ;;
  esac
}
