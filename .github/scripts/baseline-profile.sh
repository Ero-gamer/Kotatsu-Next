#!/usr/bin/env bash
# Runs inside the emulator: starts the (non-minified release) app, walks through a few screens, forces ART to
# write its profile, converts it to baseline-profile rules (profman) and leaves them in profile-out/.
set -x
APK=$(ls app/build/outputs/apk/release/*.apk | head -1)
BT=$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)
PKG=$("$ANDROID_HOME/build-tools/$BT/aapt2" dump packagename "$APK")
mkdir -p profile-out
adb root; sleep 3
adb install -r -t "$APK" || exit 1
adb shell cmd package compile -m verify -f "$PKG"
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1
sleep 25
# navigation bar taps, scrolling, back: best effort, none of it may fail the run
for round in 1 2 3; do
  for x in 150 400 650 900; do adb shell input tap "$x" 2250; sleep 3; adb shell input swipe 540 1700 540 600 400; sleep 2; adb shell input swipe 540 600 540 1700 400; sleep 2; done
done
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am start -n "$PKG/org.koitharu.kotatsu.settings.SettingsActivity" || true
sleep 6
adb shell input swipe 540 1700 540 600 400; sleep 2
adb shell am start -n "$PKG/org.koitharu.kotatsu.main.ui.MainActivity" || true
sleep 6
adb shell killall -s SIGUSR1 "$PKG" || adb shell kill -10 "$(adb shell pidof "$PKG")"
sleep 8
adb shell ls -lR /data/misc/profiles/cur/0/"$PKG" | tee profile-out/ls.txt
APKPATH=$(adb shell pm path "$PKG" | head -1 | cut -d: -f2 | tr -d '\r')
adb shell /apex/com.android.art/bin/profman --dump-classes-and-methods \
  --profile-file=/data/misc/profiles/cur/0/"$PKG"/primary.prof --apk="$APKPATH" --dex-location="$APKPATH" \
  > profile-out/profile.txt 2> profile-out/profman.err
wc -l profile-out/profile.txt; head -5 profile-out/profile.txt; head -5 profile-out/profman.err
echo "=====PROFILE-BEGIN"; cat profile-out/profile.txt; echo "=====PROFILE-END"
