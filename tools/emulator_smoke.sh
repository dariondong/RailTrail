#!/usr/bin/env bash
# Runs inside reactivecircus/android-emulator-runner. Installs the APK, launches
# RailwayPanorama, exercises search / OD / train panels and captures screenshots.
set -uxo pipefail

mkdir -p screens
adb wait-for-device
adb shell settings put global hide_error_dialogs 1 || true
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true

APK="$(find dist -name '*.apk' | head -n1 || true)"
if [ -z "${APK}" ]; then
  echo "no APK in dist/" >&2
  exit 1
fi
echo "Installing ${APK}"
adb install -r "${APK}"

shot() { adb exec-out screencap -p > "screens/$1"; }
capture_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 \
    && adb pull /sdcard/ui.xml "$1" >/dev/null 2>&1 || true
}
dismiss_anr() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 0
  adb pull /sdcard/ui.xml /tmp/ui-anr.xml >/dev/null 2>&1 || return 0
  if grep -qE "isn't responding|is not responding|not responding" /tmp/ui-anr.xml; then
    coords="$(python3 tools/emulator_tap.py /tmp/ui-anr.xml "Wait" any 2>/dev/null || true)"
    if [ -n "${coords}" ]; then
      echo "Dismissing system ANR dialog"
      adb shell input tap ${coords}
      sleep 1
    fi
  fi
}
locate_by_text() {
  dismiss_anr
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml /tmp/ui-tap.xml >/dev/null 2>&1 || return 1
  python3 tools/emulator_tap.py /tmp/ui-tap.xml "$1" "${2:-any}" 2>/dev/null
}
tap_by_text() {
  local coords
  coords="$(locate_by_text "$1" "${2:-any}")" || return 1
  echo "Tap '$1' -> ${coords}"
  adb shell input tap ${coords}
}

adb shell am start -W -n dev.dariondong.railwaypanorama/.MainActivity
sleep 8
shot 00-loading.png
# The first launch parses the bundled 12 MB snapshot on the emulator; wait up
# to about two minutes for the map UI to appear.
loaded=0
for i in 1 2 3 4 5 6 7 8; do
  dismiss_anr
  capture_ui /tmp/ui-wait.xml
  if grep -q "列在途" /tmp/ui-wait.xml; then
    loaded=1
    break
  fi
  sleep 10
done
if [ "${loaded}" != "1" ]; then
  echo "map UI did not appear in time" >&2
  shot 00-still-loading.png
  adb logcat -d -t 600 > screens/logcat-tail.txt 2>&1 || true
  exit 1
fi
sleep 4
shot 01-home.png
capture_ui screens/ui-home.xml
grep -q "中国铁路全景" screens/ui-home.xml || echo "home title text not found"
grep -q "列在途" screens/ui-home.xml || echo "train count text not found"

# Search for a train and open it.
if tap_by_text "车次、车站" any; then
  sleep 1
  adb shell input text "G1"
  sleep 2
  shot 02-search.png
  capture_ui screens/ui-search.xml
  if tap_by_text "北京南" any; then
    sleep 2
  fi
  shot 03-train.png
  capture_ui screens/ui-train.xml
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 1
fi

# Station to station query: 北京 -> 上海.
if tap_by_text "站到站" top; then
  sleep 2
  shot 04-od.png
  capture_ui screens/ui-od.xml
  if tap_by_text "车站或城市，如 北京" any; then
    sleep 1
    adb shell input text "beijing"
    sleep 1
    shot 05-od-from.png
    capture_ui screens/ui-od-from.xml
    if tap_by_text "北京" top; then
      sleep 2
    fi
  fi
  if tap_by_text "车站或城市，如 上海虹桥" any; then
    sleep 1
    adb shell input text "shanghai"
    sleep 1
    capture_ui screens/ui-od-to.xml
    if tap_by_text "上海" top; then
      sleep 8
    fi
  fi
  dismiss_anr
  shot 06-od-result.png
  capture_ui screens/ui-od-result.xml
  if tap_by_text "G501" top; then
    sleep 3
    shot 07-od-leg.png
    capture_ui screens/ui-od-leg.xml
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  fi
fi

# Bring the app back to the foreground before map gestures.
adb shell am start -W -n dev.dariondong.railwaypanorama/.MainActivity >/dev/null 2>&1 || true
sleep 3

# Map gestures and theme toggle.
adb shell input swipe 540 1200 700 1000 300
sleep 1
adb shell input swipe 540 1200 540 900 300
sleep 1
shot 08-map-moved.png
if tap_by_text "图例" any; then
  sleep 1
  shot 09-stats.png
  capture_ui screens/ui-stats.xml
  if locate_by_text "切换浅色主题" any >/dev/null 2>&1; then
    tap_by_text "切换浅色主题" any
    sleep 2
    shot 10-light.png
    capture_ui screens/ui-light.xml
  fi
fi

# Runtime evidence.
adb shell pidof dev.dariondong.railwaypanorama > screens/pid.txt 2>&1 || true
adb logcat -d -b crash > screens/crash-log.txt 2>&1 || true
if grep -q "Process: dev.dariondong.railwaypanorama" screens/crash-log.txt; then
  echo "RailwayPanorama crashed during smoke test" >&2
  exit 1
fi
adb logcat -d -t 600 > screens/logcat-tail.txt 2>&1 || true
echo "Smoke test complete."
