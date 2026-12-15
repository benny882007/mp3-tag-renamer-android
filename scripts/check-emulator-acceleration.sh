#!/usr/bin/env bash
set -euo pipefail

sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk_root" ]]; then
  echo "ANDROID_HOME and ANDROID_SDK_ROOT are unset." >&2
  exit 1
fi

emulator="$sdk_root/emulator/emulator"
if [[ ! -x "$emulator" ]]; then
  echo "Android Emulator binary not found at: $emulator" >&2
  exit 1
fi

echo "Checking Android Emulator VM acceleration before launch."
"$emulator" -accel-check
