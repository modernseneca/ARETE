#!/usr/bin/env bash
set -euo pipefail
mkdir -p emulator-results
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r org.arete.discipline.test/org.arete.discipline.NativeChecks | tee emulator-results/instrumentation.txt
grep -q 'ARETE_NATIVE_CHECKS: PASS' emulator-results/instrumentation.txt
grep -q 'INSTRUMENTATION_CODE: -1' emulator-results/instrumentation.txt
python3 tests/emulator_smoke.py
