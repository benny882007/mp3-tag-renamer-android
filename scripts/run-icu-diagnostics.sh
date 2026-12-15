#!/usr/bin/env bash
set -uo pipefail

OUT_DIR="build/icu-diagnostics"
mkdir -p "$OUT_DIR"

capture_adb() {
  local output="$1"
  shift
  adb "$@" > "$OUT_DIR/$output" 2>&1 || true
}

capture_device_diagnostics() {
  local suffix="$1"

  capture_adb "logcat-${API_LABEL}-${suffix}.txt" logcat -d -b all -v threadtime
  grep -F "PlatformIcuDiagnostics" "$OUT_DIR/logcat-${API_LABEL}-${suffix}.txt" \
    > "$OUT_DIR/api-${API_LABEL}-${suffix}.log" || true
  capture_adb "last-anr-${API_LABEL}-${suffix}.txt" shell dumpsys activity lastanr
  capture_adb "activity-processes-${API_LABEL}-${suffix}.txt" shell dumpsys activity processes
  capture_adb "cpuinfo-${API_LABEL}-${suffix}.txt" shell dumpsys cpuinfo
  capture_adb "meminfo-${API_LABEL}-${suffix}.txt" shell dumpsys -t 30 meminfo
  capture_adb "process-list-${API_LABEL}-${suffix}.txt" shell ps -A
  capture_adb "system-properties-${API_LABEL}-${suffix}.txt" shell getprop
}

echo "Waiting for the emulator ADB transport."
if ! timeout 180 adb wait-for-device; then
  capture_adb "adb-devices-${API_LABEL}.txt" devices -l
  exit 1
fi

adb get-state > "$OUT_DIR/adb-state-${API_LABEL}.txt" 2>&1 || {
  capture_adb "adb-devices-${API_LABEL}.txt" devices -l
  exit 1
}

echo "Waiting for Android boot and Package Manager readiness."
ready=0
for attempt in $(seq 1 120); do
  boot_completed="$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
  package_manager_ready="$(adb shell pm path android 2>/dev/null | tr -d '\r')"
  if [ "$boot_completed" = "1" ] && [[ "$package_manager_ready" == package:* ]]; then
    ready=1
    break
  fi
  sleep 5
done

capture_adb "boot-state-${API_LABEL}.txt" shell getprop
if [ "$ready" -ne 1 ]; then
  capture_device_diagnostics "readiness-failure"
  exit 1
fi

adb install -r app/build/outputs/apk/debug/app-debug.apk \
  > "$OUT_DIR/install-app-${API_LABEL}.txt" 2>&1
install_status=$?

if [ "$install_status" -eq 0 ]; then
  adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk \
    > "$OUT_DIR/install-test-${API_LABEL}.txt" 2>&1
  install_status=$?
fi

if [ "$install_status" -ne 0 ]; then
  capture_device_diagnostics "install-failure"
  exit "$install_status"
fi

capture_adb "instrumentations-${API_LABEL}.txt" shell pm list instrumentation
capture_adb "pre-instrumentation-logcat-${API_LABEL}.txt" logcat -d -b all -v threadtime
capture_adb "pre-instrumentation-last-anr-${API_LABEL}.txt" shell dumpsys activity lastanr
adb logcat -c

attempt_file="$OUT_DIR/instrumentation-${API_LABEL}.txt"
echo "Starting ICU instrumentation once; preserving the complete failure state."
timeout 900 adb shell am instrument -w -r \
  com.benny882007.mptagrenamer.test/androidx.test.runner.AndroidJUnitRunner \
  > "$attempt_file" 2>&1
test_status=$?

if [ "$test_status" -eq 0 ] \
  && grep -q "INSTRUMENTATION_CODE: -1" "$attempt_file" \
  && grep -q "OK (1 test)" "$attempt_file"; then
  capture_device_diagnostics "success"
  exit 0
fi

echo "Instrumentation failed (exit=$test_status); collecting emulator and ANR diagnostics."
capture_device_diagnostics "failure"
capture_adb "dropbox-data-app-anr-${API_LABEL}.txt" shell dumpsys dropbox --print data_app_anr
capture_adb "dropbox-system-app-anr-${API_LABEL}.txt" shell dumpsys dropbox --print system_app_anr
capture_adb "dropbox-data-app-crash-${API_LABEL}.txt" shell dumpsys dropbox --print data_app_crash
capture_adb "dropbox-system-app-crash-${API_LABEL}.txt" shell dumpsys dropbox --print system_app_crash

if [ "$test_status" -eq 0 ]; then
  exit 1
fi
exit "$test_status"
