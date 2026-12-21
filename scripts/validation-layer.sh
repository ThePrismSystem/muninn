#!/usr/bin/env bash
# Puts Khronos's Vulkan validation layer into Muninn Bench's debug build, for development
# only: CI never runs this, and the layer stays out of git. A debug build then validates a
# visit on the phone's own driver once `adb shell setprop debug.muninn.validation 1` is set.
set -euo pipefail

VERSION="1.4.370.0"
URL="https://github.com/KhronosGroup/Vulkan-ValidationLayers/releases/download/vulkan-sdk-${VERSION}/android-binaries-${VERSION}.zip"
SHA256="fc64f2a2276d78fbc77b9b35fe186d6ac835ff2585a89305d9b2d2c5eff63bf2"
LIBS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../android/bench/src" && pwd)/debug/jniLibs"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
curl --fail --location --silent --show-error --output "$work/layers.zip" "$URL"
echo "$SHA256  $work/layers.zip" | sha256sum --check --quiet
unzip -q "$work/layers.zip" -d "$work/unpacked"
for abi in arm64-v8a x86_64; do
  layer="$(find "$work/unpacked" -path "*/$abi/libVkLayer_khronos_validation.so" | head -n 1)"
  if [[ -z "$layer" ]]; then
    echo "The release has no validation layer for $abi" >&2
    exit 1
  fi
  mkdir -p "$LIBS_DIR/$abi"
  cp "$layer" "$LIBS_DIR/$abi/"
done
echo "Validation layers copied into $LIBS_DIR"
