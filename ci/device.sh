#!/usr/bin/env bash
# Starts an Android emulator, installs Jarvis and its device test, runs it, and prints what happened (text and pictures)
# into the job's log. Usage: device.sh API_LEVEL APP.apk TEST.apk
set -u
api="$1"; app="$2"; test="$3"
sdk="$ANDROID_HOME"
bin="$sdk/cmdline-tools/latest/bin"
image="system-images;android-$api;google_apis;x86_64"

export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"

echo "::group::Emulator"
yes 2>/dev/null | "$bin/sdkmanager" --licenses > /dev/null
"$bin/sdkmanager" "$image" emulator platform-tools > /tmp/sdk.log 2>&1 || { tail -20 /tmp/sdk.log; "$bin/sdkmanager" --list 2>/dev/null | grep "system-images;android-3[4-9].*x86_64"; exit 1; }
echo no | "$bin/avdmanager" create avd -n jarvis -k "$image" --force > /dev/null
cfg="$ANDROID_AVD_HOME/jarvis.avd/config.ini"
[ -f "$cfg" ] || { echo "no virtual device was made"; "$bin/avdmanager" list avd; exit 1; }
{ echo "hw.lcd.width=720"; echo "hw.lcd.height=1600"; echo "hw.lcd.density=280"; echo "hw.ramSize=4096"; echo "hw.keyboard=yes"; echo "disk.dataPartition.size=6G"; } >> "$cfg"
nohup "$sdk/emulator/emulator" -avd jarvis -no-window -gpu swiftshader_indirect -no-audio -no-boot-anim -no-snapshot -camera-back emulated -no-metrics > /tmp/emulator.log 2>&1 &
emu=$!
export PATH="$sdk/platform-tools:$PATH"
adb start-server > /dev/null 2>&1
for i in $(seq 1 150); do
  kill -0 "$emu" 2>/dev/null || { echo "the emulator died"; tail -40 /tmp/emulator.log; exit 1; }
  [ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
  sleep 2
done
[ "$i" = 150 ] && { echo "never finished starting"; tail -40 /tmp/emulator.log; exit 1; }
echo "booted after $SECONDS s: Android $(adb shell getprop ro.build.version.release | tr -d '\r')"
adb root; sleep 2; timeout 60 adb wait-for-device
echo "::endgroup::"

adb shell settings put global verifier_verify_adb_installs 0
adb install -r -g "$app" || exit 1
adb install -r -g "$test" || exit 1
adb shell appops set ai.nexus.app WRITE_SETTINGS allow
adb shell cmd notification allow_dnd ai.nexus.app
adb shell cmd notification allow_listener ai.nexus.app/ai.nexus.app.service.Notices
adb shell dumpsys deviceidle whitelist +ai.nexus.app > /dev/null
adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:"
id=$(adb shell "content query --uri content://com.android.contacts/raw_contacts --projection _id" | tr -d '\r' | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | tail -1)
adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'Rahul Sharma'"
adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:5556 --bind data2:i:2"
# Let the phone settle after its first start: it is busy for a while.
sleep 25

adb logcat -G 16M; adb logcat -c
echo "::group::Test"
timeout 900 adb shell am instrument -w ai.nexus.app.test/ai.nexus.app.device.DeviceTest
echo "::endgroup::"

adb logcat -d -v epoch > /tmp/logcat.txt
echo "=== LOG"
grep -E " (JarvisTest|JarvisTiming|JarvisTrace|FakeEars|FakeChat) *:| ActivityTaskManager: (START|Displayed|Background)| ActivityTaskManager: .*(BAL|blocked)|AndroidRuntime.*(FATAL|ai.nexus|Exception|	at )|ActivityManager: .*ANR|ForegroundService.*nexus" /tmp/logcat.txt | grep -v "FakeEars: heard" | cut -c1-400 | tail -3000
echo "=== WARNINGS"
grep -E " [WEF] .*(ai\.nexus|nexus)" /tmp/logcat.txt | cut -c1-300 | sort -k5 -u | head -60
echo "=== SHOTS"
adb pull /data/local/tmp/shots /tmp/shots > /dev/null 2>&1
python3 -c "import PIL" 2>/dev/null || pip install --quiet --break-system-packages pillow 2>&1 | tail -1
python3 - <<'PY'
import base64, glob, io, os
from PIL import Image
for f in sorted(glob.glob("/tmp/shots/*.png")):
    try: im = Image.open(f).convert("RGB")
    except Exception as e: print("bad picture", f, e); continue
    im = im.resize((360, round(360 * im.height / im.width)), Image.LANCZOS)
    b = io.BytesIO(); im.save(b, "WEBP", quality=62)
    print("SHOT", os.path.basename(f)[:-4], base64.b64encode(b.getvalue()).decode())
PY
echo "=== END"
adb emu kill > /dev/null 2>&1
grep -q "JarvisTest: FAILURES 0" /tmp/logcat.txt
