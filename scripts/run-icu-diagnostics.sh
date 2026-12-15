#!/usr/bin/env bash
set +e

mkdir -p build/icu-diagnostics

if [ "$API_LABEL" = "35" ]; then
  echo "Allowing the minimum-API emulator to settle before instrumentation."
  sleep 60
fi

adb get-state > "build/icu-diagnostics/adb-state-${API_LABEL}.txt" 2>&1
device_status=$?
if [ "$device_status" -ne 0 ]; then
  adb devices -l > "build/icu-diagnostics/adb-devices-${API_LABEL}.txt" 2>&1
  exit "$device_status"
fi

adb install -r app/build/outputs/apk/debug/app-debug.apk > "build/icu-diagnostics/install-app-${API_LABEL}.txt" 2>&1
install_status=$?

if [ "$install_status" -eq 0 ]; then
  adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk > "build/icu-diagnostics/install-test-${API_LABEL}.txt" 2>&1
  install_status=$?
fi

test_status=1
if [ "$install_status" -eq 0 ]; then
  adb shell pm list instrumentation > "build/icu-diagnostics/instrumentations-${API_LABEL}.txt" 2>&1
  for attempt in 1 2; do
    adb shell am force-stop com.benny882007.mptagrenamer >/dev/null 2>&1
    adb shell am force-stop com.benny882007.mptagrenamer.test >/dev/null 2>&1
    adb logcat -c
    attempt_file="build/icu-diagnostics/instrumentation-${API_LABEL}-attempt-${attempt}.txt"
    adb shell am instrument -w -r com.benny882007.mptagrenamer.test/androidx.test.runner.AndroidJUnitRunner > "$attempt_file" 2>&1
    cp "$attempt_file" "build/icu-diagnostics/instrumentation-${API_LABEL}.txt"
    if grep -q "INSTRUMENTATION_CODE: -1" "$attempt_file" && grep -q "OK (1 test)" "$attempt_file"; then
      test_status=0
      break
    fi
    if [ "$attempt" -lt 2 ]; then
      echo "Instrumentation did not complete successfully on attempt $attempt; waiting 30s before retry."
      sleep 30
    fi
  done
else
  test_status="$install_status"
fi

adb logcat -d -v threadtime > "build/icu-diagnostics/logcat-${API_LABEL}.txt" 2>&1
grep -F "PlatformIcuDiagnostics" "build/icu-diagnostics/logcat-${API_LABEL}.txt" > "build/icu-diagnostics/api-${API_LABEL}.log" || true

if [ "$install_status" -ne 0 ]; then
  exit "$install_status"
fi
if [ "$test_status" -ne 0 ]; then
  exit "$test_status"
fi
