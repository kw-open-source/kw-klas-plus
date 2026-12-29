#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
serial="${ANDROID_SERIAL:-$(adb get-serialno)}"
[[ -n "$serial" && "$serial" != unknown ]] || exit 1
export ANDROID_SERIAL="$serial"
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
E2E_ANDROID_DEVICE="$serial" bash e2e/run-ci.sh android
adb shell pm clear com.icecream.kwklasplus
rm -rf androidApp/build/outputs/androidTest-results/connected
./gradlew :androidApp:connectedDebugAndroidTest --stacktrace
python3 - <<'CHECK_REPORTS'
from pathlib import Path
from xml.etree import ElementTree

reports = Path("androidApp/build/outputs/androidTest-results/connected")
if not reports.is_dir():
    raise SystemExit("Android instrumentation report directory is missing")
xml_files = sorted(reports.rglob("*.xml"))
if not xml_files:
    raise SystemExit("Android instrumentation produced no XML reports")
cases = []
for path in xml_files:
    root = ElementTree.parse(path).getroot()
    if int(root.get("errors", "0") or 0) > 0 or int(root.get("failures", "0") or 0) > 0:
        raise SystemExit(f"Android instrumentation suite reported failure: {path}")
    cases.extend(root.iter("testcase"))
if not any(case.find("skipped") is None for case in cases):
    raise SystemExit("Android instrumentation did not run any tests")
if any(case.find("failure") is not None or case.find("error") is not None for case in cases):
    raise SystemExit("Android instrumentation failed")
CHECK_REPORTS
