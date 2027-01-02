#!/usr/bin/env bash
# Run only on a disposable test emulator. Does not change the default HOME.
set -euo pipefail
pkg=com.apexdrive.launcher.debug
component="$pkg/com.apexdrive.launcher.MainActivity"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
adb shell wm size 1024x600
adb shell wm density 160
adb shell input keyevent 82
adb shell am force-stop "$pkg"
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
launch() { adb shell am start -W -n "$component"; }
expect() {
  sleep 1
  screen=$(adb shell dumpsys activity top)
  grep -E -q "\.\.S\.\.\.\.\. .*id/railBtn$1}" <<< "$screen" || {
    echo "Expected $1"
    grep -E 'appRoot|driverRail|railBtn' <<< "$screen" || true
    adb logcat -d -s AndroidRuntime:E
    exit 1
  }
  echo "Passed $1"
}
tap_rail() {
  local target="$1"
  local coords
  coords=$(awk -v id="id/railBtn${target}}" '
    /DecorView/ { in_tree=1; next }
    !in_tree { next }
    {
      match($0, /^ */)
      ind = RLENGTH
      if (match($0, /[0-9]+,[0-9]+-[0-9]+,[0-9]+/)) {
        split(substr($0, RSTART, RLENGTH), b, /[,-]/)
        px = 0; py = 0
        for (d = ind - 1; d >= 0; d--) {
          if (d in ox) { px = ox[d]; py = oy[d]; break }
        }
        x1 = px + b[1]; y1 = py + b[2]; x2 = px + b[3]; y2 = py + b[4]
        ox[ind] = x1; oy[ind] = y1
        for (k in ox) if (k > ind) { delete ox[k]; delete oy[k] }
        if (index($0, id) > 0) {
          printf "%d %d\n", int((x1 + x2) / 2), int((y1 + y2) / 2)
          exit
        }
      }
    }
  ' <<< "$screen")
  test -n "$coords" || { echo "Could not find bounds for railBtn$target"; exit 1; }
  read -r tx ty <<< "$coords"
  adb shell input tap "$tx" "$ty"
}
launch
expect Dash
for tab in Maps Audio CarPlay Apps Setup Dash; do
  tap_rail "$tab"
  expect "$tab"
done
adb shell am force-stop "$pkg"
adb shell pm revoke "$pkg" android.permission.ACCESS_FINE_LOCATION
adb shell pm revoke "$pkg" android.permission.ACCESS_COARSE_LOCATION
sleep 1
launch
sleep 1
adb shell uiautomator dump /data/local/tmp/permission.xml >/dev/null
button=$(adb shell cat /data/local/tmp/permission.xml | tr '>' '\n' | grep 'permission_deny_button' | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
read -r left top right bottom <<< "$button"
adb shell input tap "$(((left+right)/2))" "$(((top+bottom)/2))"
expect Dash
adb shell pm grant "$pkg" android.permission.ACCESS_COARSE_LOCATION
adb shell pm grant "$pkg" android.permission.ACCESS_FINE_LOCATION
adb shell am force-stop "$pkg"
launch
expect Dash
adb shell am force-stop "$pkg"
# Seed the same persisted condition as three interrupted launches.
now=$(adb shell cat /proc/uptime | awk '{printf "%.0f", $1*1000}')
printf '<map><boolean name="boot_in_progress" value="true"/><int name="boot_failures" value="2"/><long name="boot_window_start" value="%s"/></map>' "$now" | adb shell -T "run-as $pkg sh -c 'cat > shared_prefs/ad_boot_guard.xml'"
launch
sleep 1
guard=$(adb shell run-as "$pkg" cat shared_prefs/ad_boot_guard.xml)
grep -q 'boot_failures" value="3"' <<< "$guard"
echo "Passed Safe Mode"
adb shell am force-stop "$pkg"
launch
expect Dash
