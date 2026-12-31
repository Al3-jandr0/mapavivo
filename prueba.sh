P=com.pronectis.mapavivo
shot(){ adb exec-out screencap -p > out/$1.png; }
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml >/dev/null
 c=$(python3 - "$1" <<'Q'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if re.search('(content-desc|text)="'+('[^"]*' if sys.argv[1][0]=='~' else '')+re.escape(sys.argv[1].lstrip('~'))+'"',n):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
Q
); echo "tap $1 -> $c"; [ -n "$c" ] && adb shell input tap $c; sleep 2; }
seed(){ adb push -q $1 /data/local/tmp/p.xml; adb shell "run-as $P mkdir -p shared_prefs; run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION; do adb shell pm grant $P android.permission.$p; done; }

APK=out/app-debug.apk; [ "$MODO" = viejo ] && APK=viejo.apk
adb root >/dev/null; adb wait-for-device; adb shell settings put global hide_error_dialogs 1; tap "Wait"
adb install $APK >/dev/null; seed p.xml; adb logcat -c; adb logcat -G 4M
adb emu geo fix -58.3645 -34.6085 >/dev/null; adb emu sensor set acceleration 0:6:7.8 >/dev/null; adb emu sensor set magnetic-field 0:22:-20 >/dev/null
cpu(){ echo "[cpu $1]"; adb shell top -b -n 2 -d 4 | grep mapavivo | tail -1; }
abrir(){ adb shell am start -n $P/.SettingsActivity >/dev/null 2>&1; sleep $1; }
fijar(){ abrir 5; tap "Usar como fondo"; sleep 5; [ -n "$1" ] && shot $1-vista; tap "Set wallpaper"; tap "$2"; adb shell input keyevent HOME; sleep 6; [ -n "$1" ] && shot $1-inicio; echo "pid $(adb shell pidof $P)"; adb shell dumpsys wallpaper | grep mWallpaperComponent | head -1; }
if [ "$MODO" = ver ]; then
 abrir 12; fijar 01 "Home screen and lock screen"; sleep 10; cpu quieto
 adb shell screenrecord --time-limit 14 --size 540x1200 --bit-rate 3000000 /sdcard/v.mp4 & sleep 4; adb emu sensor set acceleration 6:5:5.5 >/dev/null; sleep 5; adb emu sensor set acceleration -4:6:6.6 >/dev/null; wait; sleep 1; adb pull /sdcard/v.mp4 out/v.mp4 >/dev/null
 adb shell input keyevent POWER; sleep 3; adb shell input keyevent POWER; sleep 1; shot 11-bloqueo; adb shell dumpsys window | grep -iE "isKeyguardShowing|mDreamingLockscreen" | head -2
else
 for n in 1 2 3 4; do fijar "" "Home screen"; done; fijar 01 "Home screen and lock screen"
fi
adb shell "ls /data/anr; for f in /data/anr/*; do grep -A45 '\"main\" prio' \$f | head -60; grep -A25 'RenderThread' \$f | head -50; done" > out/anr.txt 2>&1
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime|WallpaperManagerService|ANR in|Reason:|DEBUG  :|service gone|crashed service|spent [0-9]+ms|Skipped" | grep -v "uiautomator\|Cannot extract\|WPMS" | tail -150 > out/log.txt
echo "FATAL $(grep -c 'FATAL EXC' out/log.txt) ANR $(grep -c 'ANR in com.pron' out/log.txt) caidas $(grep -c 'service gone' out/log.txt)"
true
