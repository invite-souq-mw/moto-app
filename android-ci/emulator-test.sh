set -x
PKG=com.invitesouq.moto
APK=out/moto-app.apk
adb shell getprop ro.build.version.sdk
adb install -r "$APK" || exit 1
adb shell pm list packages | grep moto
adb shell dumpsys package $PKG | grep -E "versionCode|versionName|targetSdk" | head -5

shot () { adb exec-out screencap -p > "$1"; }

runq () {
  adb shell am force-stop $PKG; sleep 1
  adb shell am start -n $PKG/.MainActivity --es screen "$1" $2
  sleep $4
  shot "$3"
}

run () {
  adb shell am force-stop $PKG; sleep 1
  adb shell am start -n $PKG/.MainActivity --es screen "$1" $2
  sleep 6
  shot "$3"
}

adb shell am start -n $PKG/.MainActivity
sleep 9
shot 01-home.png
adb shell pidof $PKG

run lessons "" 02-lessons.png
run ride "--ei unlock 5" 03-ride.png
run pull "--ei unlock 5" 04-pull.png
runq stall "--ei unlock 5" 05-stall.png 3
run free "--ei kmh 42" 06-free.png
run shift "--ei unlock 5" 07-shift.png
run garage "" 08-garage.png
run garage "--es job spark" 09-garage-job.png
run help "" 10-help.png

echo "--- crashes ---"
adb logcat -d | grep -iE "FATAL EXCEPTION|AndroidRuntime.*(Error|Exception)" | tail -20 || true
echo "--- moto log ---"
adb logcat -d | grep -E "MOTO" | tail -40 || true
ls -la *.png
