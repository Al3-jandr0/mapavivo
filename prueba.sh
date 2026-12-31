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
rot(){ adb emu physicalmodel set rotation $1; sleep 5; }
sens(){ echo "[$1] sensores:"; adb shell dumpsys sensorservice | grep -iE "mapavivo" | head -4; echo "[$1] ubicacion:"; adb shell dumpsys location | grep -iE "mapavivo" | grep -iE "request|active" | head -3; echo "[$1] cpu:"; adb shell top -b -n 1 -d 3 | grep mapavivo | head -2; }
tap "Inclinar el mapa"; sleep 4
tap "Usar como fondo"; sleep 10; shot 02-previa; tap "Set wallpaper"; tap "Home screen and lock screen"; adb shell input keyevent HOME; sleep 10; shot 03-inicio
rot 0:0:90; shot 04-giro90; rot 0:0:180; shot 05-giro180; rot -45:0:0; shot 06-parado; sens visible; sleep 6; sens quieto
adb emu geo fix -58.3645 -34.6040; sleep 9; shot 07-movido
adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 13; sens tapado
adb shell input keyevent HOME; sleep 2; shot 08-vuelta
adb shell input keyevent POWER; sleep 3; adb shell input keyevent POWER; sleep 4; shot 09-bloqueo; adb shell wm dismiss-keyguard; sleep 3; shot 10-desbloqueado
adb shell am start -n $P/.SettingsActivity >/dev/null; sleep 6; tap "Elegir estilo"; tap "VICE: NEÓN"; sleep 3; adb shell input keyevent BACK; tap "Ajustes"; shot 11-ajustes; adb shell input keyevent HOME; sleep 6; shot 12-neon
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime: |Mbgl .*(E|W)" | grep -v uiautomator | tail -100 > out/log.txt
grep -c "FATAL EXCEPTION" out/log.txt; grep -A12 "FATAL EXC\|MapaVivo" out/log.txt | head -40; adb shell dumpsys wallpaper | grep "mWallpaperComponent"
true
