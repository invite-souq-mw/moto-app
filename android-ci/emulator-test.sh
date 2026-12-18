set -x
PKG=com.invitesouq.moto
APK=out/moto-app.apk
adb shell getprop ro.build.version.sdk
adb install -r "$APK" || exit 1
adb shell pm list packages | grep moto
adb shell dumpsys package $PKG | grep -E "versionCode|versionName|targetSdk" | head -5

shot () { adb exec-out screencap -p > "$1"; }

# الرئيسية
adb shell am start -n $PKG/.MainActivity
sleep 9
shot 01-home.png
adb shell pidof $PKG

# التمارين
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen lessons
sleep 5
shot 02-lessons.png

# السواقة (تمرين الطلعة)
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen pull
sleep 6
shot 03-ride.png

# الإبطال (سيب الدبرياج)
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen stall
sleep 6
shot 04-stall.png

# مشي حر بسرعة
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen free --ei kmh 42
sleep 6
shot 05-free.png

# الغيارات
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen shift
sleep 6
shot 06-shift.png

# الورشة
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen garage
sleep 6
shot 07-garage.png

# الورشة + فتح عطل (دوس على نقطة البوجيه)
adb shell input tap 0 0 >/dev/null 2>&1 || true
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen garage --es job spark
sleep 6
shot 08-garage-job.png

# المساعدة
adb shell am force-stop $PKG; sleep 1
adb shell am start -n $PKG/.MainActivity --es screen help
sleep 5
shot 09-help.png

echo "--- crashes ---"
adb logcat -d | grep -iE "FATAL EXCEPTION|AndroidRuntime.*(Error|Exception)" | tail -20 || true
echo "--- app log ---"
adb logcat -d | grep -i "moto" | tail -20 || true
ls -la *.png
