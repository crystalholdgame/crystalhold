#!/usr/bin/env bash
# Start the optimized (R8) release APK on the emulator and look for crashes. Run inside the emulator runner.
# Usage: smoke.sh <release.apk> <output dir>
APK="$1"; OUT="$2"; mkdir -p "$OUT"
PKG=com.crystalhold.td
fail=0

adb install -r "$APK" || { echo "install failed"; exit 1; }
adb logcat -c
adb shell am start -W -n "$PKG/.MainActivity"
sleep 90   # the game loads its first models and shows the menu; the start-up watchdog would act after 60 s of no progress

adb exec-out screencap -p > "$OUT/screen.png" || true
adb logcat -d > "$OUT/logcat.txt"
PID=$(adb shell pidof "$PKG" | tr -d '\r')
echo "pid: ${PID:-none}"
[ -z "$PID" ] && { echo "FAIL: the app is not running (crashed or was killed)"; fail=1; }

if grep -E "Process: $PKG" "$OUT/logcat.txt"; then
  echo "FAIL: crash of $PKG"; grep -A25 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -80; fail=1
fi
if grep -E "NoSuchMethodError|NoSuchFieldError|ClassNotFoundException|NoClassDefFoundError|VerifyError|AndroidApp\.[A-Za-z]+ is not a function" "$OUT/logcat.txt"; then
  echo "FAIL: missing class/method after R8"; fail=1
fi
echo "----- last lines of the app's own log -----"
adb logcat -d --pid="${PID:-0}" 2>/dev/null | tail -40
exit $fail
