#!/usr/bin/env bash
# The Android checks. Each job in .github/workflows/android.yml runs one step;
# run `all` locally before pushing. Needs JDK 17 and the Android SDK
# (ANDROID_HOME); Gradle comes from the wrapper in android/.

ANDROID_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../android" && pwd)"
# Muninn Bench's native build uses this NDK too (android/bench/build.gradle.kts).
NDK_VERSION="30.0.16248370"

usage() {
  cat <<USAGE
Usage: $0 <step>

Steps:
  lint    ktlint, detekt and Android Lint, failing on any warning, and clang-format
  test    Unit tests, then Kover failing under 80% of lines
  build   Debug and release (minified) APKs
  all     Every step above
USAGE
}

gradle() {
  "$ANDROID_DIR/gradlew" -p "$ANDROID_DIR" "$@"
}

# Checks Muninn Bench's C++ against android/.clang-format with the NDK's clang-format,
# installing the NDK first when it's missing.
clang_format() {
  local ndk="$ANDROID_HOME/ndk/$NDK_VERSION"
  if [[ ! -d "$ndk" ]]; then
    "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "ndk;$NDK_VERSION" >/dev/null
  fi
  local files
  mapfile -t files < <(find "$ANDROID_DIR/bench/src/main/cpp" -name '*.cpp' -o -name '*.h')
  "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/clang-format" --dry-run --Werror "${files[@]}"
}

step_lint() {
  gradle ktlintCheck detekt lintDebug
  clang_format
}

step_test() {
  gradle testDebugUnitTest koverVerifyDebug koverXmlReportDebug
}

step_build() {
  gradle assembleDebug assembleRelease
}

main() {
  set -euo pipefail
  local step="${1:-}"
  case "$step" in
    lint | test | build)
      "step_$step"
      ;;
    all)
      local name
      for name in lint test build; do
        echo "-- $name"
        "step_$name"
      done
      ;;
    -h | --help)
      usage
      ;;
    *)
      usage >&2
      exit 2
      ;;
  esac
}

if [[ "${BASH_SOURCE[0]}" == "${0}" ]]; then
  main "$@"
fi
