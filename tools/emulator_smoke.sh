#!/usr/bin/env bash
# Runs inside reactivecircus/android-emulator-runner. Installs the APK, launches
# RailTrail, exercises search / OD / train panels and captures screenshots.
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
adb shell pm grant dev.dariondong.railtrail android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell cmd appops set dev.dariondong.railtrail POST_NOTIFICATION allow >/dev/null 2>&1 || true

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

adb shell am start -W -n dev.dariondong.railtrail/.MainActivity
shot 00-splash.png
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
grep -q "RailTrail" screens/ui-home.xml || echo "home title text not found"
grep -q "列在途" screens/ui-home.xml || echo "train count text not found"

# Home: pick a favorite station/city (Beijing).
if tap_by_text "选择常用车站" any; then
  sleep 1
  shot 02-station-picker.png
  capture_ui screens/ui-station-picker.xml
  if tap_by_text "车站、城市或拼音首字母" any; then sleep 1; fi
  adb shell input text "beijing"
  sleep 1
  shot 02b-picker-typed.png
  if tap_by_text "北京" top; then
    sleep 2
  fi
fi
sleep 2
shot 03-home-station.png
capture_ui screens/ui-home-station.xml

# Home search -> map train panel.
if tap_by_text "车次、车站" any; then
  sleep 1
  adb shell input text "G1"
  sleep 2
  shot 04-search.png
  capture_ui screens/ui-search.xml
  if tap_by_text "北京南" top; then
    sleep 3
  fi
  shot 05-train-from-home.png
  capture_ui screens/ui-train-from-home.xml
  # Expand and collapse the timetable.
  if tap_by_text "展开时刻表" any; then
    sleep 1
    shot 05e-panel-expanded.png
    capture_ui screens/ui-panel-expanded.xml
    if tap_by_text "收起时刻表" any; then sleep 1; fi
  fi
  # Optional rail.re train history lookup.
  if tap_by_text "历史担当" any; then
    sleep 6
    shot 05f-rail-history.png
    capture_ui screens/ui-rail-history.xml
    if tap_by_text "关闭" any; then sleep 1; fi
  fi
  # Generate a share card and open the system share sheet.
  if tap_by_text "分享" any; then
    sleep 3
    shot 05a-share.png
    capture_ui screens/ui-share.xml
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  fi
  # Full-screen landscape clock while tracking the selected train.
  if tap_by_text "大时钟" any; then
    sleep 2
    if tap_by_text "Got it" any; then
      sleep 1
    fi
    shot 05g-clock.png
    capture_ui screens/ui-clock.xml
    adb shell input keyevent KEYCODE_BACK
    sleep 3
  fi
  # Subscribe to this train (full journey) and verify the ongoing notification.
  if tap_by_text "订阅" any; then
    sleep 2
    shot 05b-subscribe-dialog.png
    capture_ui screens/ui-subscribe-dialog.xml
    if tap_by_text "部分路段" any; then
      sleep 1
      shot 05b2-partial.png
      capture_ui screens/ui-subscribe-partial.xml
    fi
    if tap_by_text "确认订阅" any; then
      sleep 8
      shot 05c-subscribed.png
      capture_ui screens/ui-subscribed.xml
      adb shell dumpsys package dev.dariondong.railtrail > screens/package-dump.txt 2>&1 || true
      adb shell cmd appops get dev.dariondong.railtrail POST_NOTIFICATION >> screens/package-dump.txt 2>&1 || true
      adb logcat -d -s RailSub:I > screens/subscription-log.txt 2>&1 || true
      adb shell dumpsys activity services dev.dariondong.railtrail > screens/subscription-service.txt 2>&1 || true
      adb shell dumpsys notification --noredact > screens/notifications.txt 2>&1 || true
    fi
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  sleep 2
  shot 05d-home-subscription.png
  capture_ui screens/ui-home-subscription.xml
  adb shell dumpsys notification --noredact > screens/notifications-home.txt 2>&1 || true
fi

# Station-to-station tab: Beijing -> Shanghai.
if tap_by_text "站到站" any; then
  sleep 2
  shot 06-od.png
  capture_ui screens/ui-od.xml
  if tap_by_text "车站或城市，如 北京" any; then
    sleep 1
    adb shell input text "beijing"
    sleep 1
    if tap_by_text "北京" top; then
      sleep 2
    fi
  fi
  if tap_by_text "车站或城市，如 上海虹桥" any; then
    sleep 1
    adb shell input text "shanghai"
    sleep 1
    if tap_by_text "上海" top; then
      sleep 8
    fi
  fi
  dismiss_anr
  shot 07-od-result.png
  capture_ui screens/ui-od-result.xml
  # Move to tomorrow so transfer journeys are still upcoming, then subscribe
  # to an entire journey from the transfer tab.
  if tap_by_text "›" any; then
    sleep 1
    if tap_by_text "查询" any; then sleep 8; fi
    shot 07a-od-tomorrow.png
    capture_ui screens/ui-od-tomorrow.xml
    if tap_by_text "中转" any; then
      sleep 12
      shot 07b-transfer.png
      capture_ui screens/ui-transfer.xml
      if tap_by_text "订阅全程" any; then
        sleep 3
        shot 07c-transfer-subscribed.png
        capture_ui screens/ui-transfer-subscribed.xml
      fi
    fi
  fi
fi

# Me tab and theme.
if tap_by_text "我的" any; then
  sleep 2
  shot 09-me.png
  capture_ui screens/ui-me.xml
  if tap_by_text "关于 RailTrail" any; then
    sleep 1
    shot 09a-about.png
    capture_ui screens/ui-about.xml
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  fi
  if tap_by_text "检查并更新数据" any; then
    sleep 10
    shot 09b-data-check.png
    capture_ui screens/ui-data-update.xml
  fi
  if tap_by_text "深色主题" any; then
    sleep 2
    shot 10-light-me.png
    capture_ui screens/ui-light-me.xml
  fi
  if tap_by_text "首页" any; then
    sleep 2
    shot 11-light-home.png
    capture_ui screens/ui-light-home.xml
  fi
  if tap_by_text "我的" any; then
    sleep 1
    if tap_by_text "深色主题" any; then sleep 1; fi
  fi
fi

# Map tab.
if tap_by_text "全景" any; then
  sleep 5
  shot 12-map.png
  capture_ui screens/ui-map.xml
  adb shell input swipe 540 1300 740 1100 300
  sleep 1
  adb shell input swipe 540 1300 540 1000 300
  sleep 1
  shot 13-map-moved.png
  capture_ui screens/ui-map-moved.xml
fi

# Bring the app to the foreground for the crash check.
adb shell am start -W -n dev.dariondong.railtrail/.MainActivity >/dev/null 2>&1 || true
sleep 2

# Runtime evidence.
adb shell pidof dev.dariondong.railtrail > screens/pid.txt 2>&1 || true
adb logcat -d -b crash > screens/crash-log.txt 2>&1 || true
if grep -q "Process: dev.dariondong.railtrail" screens/crash-log.txt; then
  echo "RailTrail crashed during smoke test" >&2
  exit 1
fi
adb logcat -d -t 600 > screens/logcat-tail.txt 2>&1 || true
echo "Smoke test complete."
