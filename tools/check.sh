# Runs on an emulator: Android checks every class of the app, then CheckActivity plays on an island of our own
P=org.openisle.android
shot() { # Also prints the screen into the log, as a small picture
    timeout 60 adb exec-out screencap -p > "$1.png"
    python3 -c "import PIL" 2>/dev/null || pip install -q pillow --break-system-packages
    python3 -c "from PIL import Image; i = Image.open('$1.png').convert('RGB'); i.thumbnail((1000, 1000)); i.save('$1.jpg', quality=70)"
    echo "SHOT $1 $(base64 -w0 "$1.jpg")"
}
adb root; sleep 5; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
sleep 15
adb logcat -G 16M; adb logcat -c
adb install -r app/build/outputs/apk/check/app-check.apk || exit 1
adb shell cmd package compile -m verify -f $P
adb logcat -d | grep -E 'dex2oat.*(Verification error|Rejecting|failed to verify)' > rejected.txt
echo "=== rejected classes: $(wc -l < rejected.txt)"; cat rejected.txt
adb shell am start -W -n $P/oiandroid.app.SetupActivity > /dev/null; sleep 6; shot start
adb shell pidof $P > /dev/null && echo "start screen runs" || STOPPED=1
# Killed on purpose, as a crash in a driver would: the notes have to know of it
adb shell am start -W -n $P/oiandroid.app.CheckActivity > /dev/null; sleep 12
adb shell kill -11 $(adb shell pidof $P:game); sleep 8
adb logcat -c; adb logcat -b crash -c
adb shell am start -n $P/oiandroid.app.CheckActivity > /dev/null
for i in $(seq 100); do
    sleep 3
    adb logcat -d -s CHECK > check.log
    for page in $(grep -o 'look: .*' check.log | sed 's/look: //'); do [ -s "$page.png" ] || shot "$page"; done
    grep -q FINISHED check.log && break
done
echo "=== what it said"; cat check.log
echo "=== errors"; adb shell cat /data/data/$P/files/openisle/errors.txt > errors.txt 2>/dev/null; grep -q '^No such\|cat:' errors.txt && : > errors.txt; head -80 errors.txt
adb shell cat /data/data/$P/files/openisle/report.txt > report.txt
echo "=== report"; head -60 report.txt | cut -c1-200; adb shell cat /data/data/$P/files/openisle/last.txt
echo "=== crashes"; adb logcat -d -b crash | head -60
[ -z "$STOPPED" ] && [ ! -s rejected.txt ] && [ ! -s errors.txt ] && grep -q FINISHED check.log && ! grep -q FAILED check.log && grep -q 'CRASH NATIVE' report.txt
