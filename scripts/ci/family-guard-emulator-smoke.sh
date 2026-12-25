#!/usr/bin/env bash
# Actual UI interaction on disposable emulator. No real people/devices or actual coordinates.
set -Eeuo pipefail
api=${1:?API level}
pkg=io.github.tigaotg.openkinguard.debug.pilotv4
logs=emulator-logs
mkdir -p "$logs"
dump() {
  timeout 20 adb shell uiautomator dump /sdcard/okg-family.xml >/dev/null
  adb pull /sdcard/okg-family.xml "$logs/family-page.xml" >/dev/null
}
coordinates() {
  python3 - "$logs/family-page.xml" "$1" <<'PY'
import sys, pathlib, xml.etree.ElementTree as ET, re
for node in ET.parse(sys.argv[1]).iter('node'):
    if node.get('text') == sys.argv[2] or node.get('content-desc') == sys.argv[2]:
        x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds','')))
        if x2>x1 and y2>y1:
            print((x1+x2)//2,(y1+y2)//2); break
else: sys.exit(1)
PY
}
tap_text() {
  local label=$1 pos
  for try in {1..9}; do
    if dump && pos=$(coordinates "$label"); then
      adb shell input tap $pos
      sleep 2
      return 0
    fi
    # The bottom navigation stays visible; scroll only the page content.
    local size w h
    size=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+')
    w=${size%x*}; h=${size#*x}
    adb shell input swipe $((w/2)) $((h*3/4)) $((w/2)) $((h/4)) 450
    sleep 1
  done
  echo "FAIL missing control: $label" | tee -a "$logs/results.txt"
  return 1
}
if (( api >= 33 )); then adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS; fi
adb shell am force-stop "$pkg"
adb shell am start -W -n "$pkg/io.github.tigaotg.openkinguard.MainActivity"
sleep 3
tap_text '家人'
dump
coordinates '家庭守护' >/dev/null
echo 'PASS family guard navigation and initial inactive page' | tee -a "$logs/results.txt"
# Deadline-only session exercises explicit consent and the real connected-device FGS;
# no GPS, no remote device, no special permissions bypass.
tap_text '15分'
tap_text '确认并开始守护'
tap_text '我同意并开始'
sleep 5
adb shell dumpsys activity services "$pkg" > "$logs/family-active-services.txt"
grep -q 'FamilyGuardService' "$logs/family-active-services.txt"
echo 'PASS explicit session starts FamilyGuardService' | tee -a "$logs/results.txt"
# Return to top: stop button is near the page header.
size=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+')
w=${size%x*}; h=${size#*x}
for i in {1..4}; do adb shell input swipe $((w/2)) $((h/4)) $((w/2)) $((h*3/4)) 400; done
tap_text '停止全部采集与共享'
sleep 8
adb shell dumpsys activity services "$pkg" > "$logs/family-stopped-services.txt"
if grep -q 'FamilyGuardService' "$logs/family-stopped-services.txt"; then
  echo 'FAIL family guard service is still active' | tee -a "$logs/results.txt"; exit 1
fi
echo 'PASS explicit stop removes FamilyGuardService' | tee -a "$logs/results.txt"
adb logcat -d -v threadtime -s AndroidRuntime:E > "$logs/family-runtime.txt" || true
if grep -Fq "Process: $pkg," "$logs/family-runtime.txt"; then exit 1; fi
