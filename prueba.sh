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
 abrir 18; shot 01-app; tap "Lugares importantes"; shot 02-lugares; adb shell input keyevent BACK; sleep 1; tap "Misiones"; tap "Nueva misión"; shot 03-mision; adb shell input keyevent BACK; sleep 1; tap "Ajustes"; shot 04-ajustes; tap "Negocios en el mapa"; shot 05-negocios; adb shell input keyevent BACK; sleep 1
 fijar 06 "Home screen and lock screen"; sleep 10; shot 07-quieto; cpu quieto
 adb emu sensor set magnetic-field 12:18:-20; sleep 0.4; shot 08-vaiven; sleep 9; shot 09-vuelve
 adb emu sensor set acceleration 4:6:6.6; sleep 0.4; shot 10-ladeado; cpu despues
 adb shell input keyevent POWER; sleep 3; adb shell input keyevent POWER; sleep 4; shot 11-bloqueo; adb shell wm dismiss-keyguard; sleep 1; shot 12-entrada
 abrir 4; cpu tapado
 adb shell am force-stop $P; adb shell "run-as $P sed -i 's|</map>|<int name=\"live_opening_pid\" value=\"99999\" /></map>|' shared_prefs/mapa_vivo.xml"; adb shell input keyevent HOME; sleep 3; fijar 13-respaldo "Home screen"; sleep 8; shot 14-respaldo; cpu respaldo
 abrir 5; tap "Ajustes"; adb shell input swipe 540 2000 540 900 300; sleep 1; tap "Diagnóstico del fondo"; shot 15-diagnostico
else
 for n in 1 2 3 4; do fijar "" "Home screen"; done; fijar 01 "Home screen and lock screen"
fi
adb shell "ls /data/anr; for f in /data/anr/*; do grep -A45 '\"main\" prio' \$f | head -60; grep -A25 'RenderThread' \$f | head -50; done" > out/anr.txt 2>&1
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime|WallpaperManagerService|ANR in|Reason:|DEBUG  :|service gone|crashed service|spent [0-9]+ms|Skipped" | grep -v "uiautomator\|Cannot extract\|WPMS" | tail -150 > out/log.txt
echo "FATAL $(grep -c 'FATAL EXC' out/log.txt) ANR $(grep -c 'ANR in com.pron' out/log.txt) caidas $(grep -c 'service gone' out/log.txt)"
true
