#!/usr/bin/env bash
set -euo pipefail
[[ "$(adb get-serialno)" == emulator-* ]] || { echo 'Use a disposable emulator for these tests.' >&2; exit 1; }
mkdir -p emulator-results
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
if (( $(adb shell getprop ro.build.version.sdk | tr -d '\r') >= 33 )); then
    adb shell pm grant org.arete.discipline android.permission.POST_NOTIFICATIONS
fi
adb shell am instrument -w -r org.arete.discipline.test/org.arete.discipline.NativeChecks | tee emulator-results/instrumentation.txt
grep -q 'ARETE_NATIVE_CHECKS: PASS' emulator-results/instrumentation.txt
grep -q 'ARETE_TIMED_DELIVERY: PASS' emulator-results/instrumentation.txt
grep -q 'INSTRUMENTATION_CODE: -1' emulator-results/instrumentation.txt
python3 tests/emulator_smoke.py
