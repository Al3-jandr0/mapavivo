P=com.pronectis.mapavivo
shot(){ adb exec-out screencap -p > out/$1.png; }
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml >/dev/null
 c=$(python3 - "$1" <<'Q'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if f'content-desc="{sys.argv[1]}"' in n or f'text="{sys.argv[1]}"' in n:
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
Q
); echo "tap $1 -> $c"; [ -n "$c" ] && adb shell input tap $c; sleep 2; }
seed(){ adb push -q $1 /data/local/tmp/p.xml; adb shell "run-as $P mkdir -p shared_prefs; run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION; do adb shell pm grant $P android.permission.$p; done; }
adb shell settings put global hide_error_dialogs 1; tap "Wait"
adb install out/app-debug.apk; seed p.xml; adb logcat -c
adb shell am start -W -n $P/.SettingsActivity; sleep 20; shot 01-misiones
tap "Elegir estilo"; tap "VICE: NEÓN"; sleep 8; shot 02-neon; tap "VICE: ATARDECER"; sleep 6; shot 03-atardecer; tap "LIBERTY CITY"; tap "LEONIDA: MISIONES"
adb shell input keyevent BACK; sleep 1
tap "Ajustes"; shot 03b-ajustes; adb shell input keyevent BACK; sleep 1
tap "Usar como fondo"; sleep 9; shot 04-previa; tap "Set wallpaper"; tap "Home screen and lock screen"; adb shell input keyevent HOME; sleep 9; tap Wait; shot 05-fondo
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime: |Mbgl .*(E|W)" | tail -200 > out/log.txt
grep -c "FATAL EXCEPTION" out/log.txt; grep -iE "mbgl|maplibre" out/log.txt | grep -iE " [EW] " | cut -c1-240 | sort -u -k6 | head -30
true
