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
adb shell settings put global hide_error_dialogs 1; tap "Wait"
adb install out/app-debug.apk; seed p.xml; adb logcat -c
adb shell am start -W -n $P/.SettingsActivity; sleep 20; shot 01-misiones
sens(){ echo "[$1]"; adb shell dumpsys sensorservice | grep "mapavivo.Compass |" ; adb shell top -b -n 2 -d 4 | grep mapavivo | tail -1; }
mag(){ adb emu sensor set magnetic-field $1; sleep 9; }
adb emu geo fix -58.3645 -34.6085; adb emu sensor set acceleration 0:0:9.81; adb emu sensor set magnetic-field 0:22:-20
tap "Misiones"; tap "Nueva misión"; tap "Qué hay que hacer (ej. Comprar café)"; adb shell input text Asado; adb shell input keyevent BACK; sleep 1; tap "~Marcar en el mapa"; tap "Guardar misión"; adb shell input swipe 700 1200 500 1300 600; sleep 2; shot 02-punto; tap "Guardar acá"; sleep 1; shot 03-marcada
tap "Usar como fondo"; sleep 8; tap "Set wallpaper"; tap "Home screen and lock screen"; adb shell input keyevent HOME; sleep 25; shot 04-inicio
sens quieto; adb shell top -H -b -n 2 -d 4 | grep -iE "mapavivo|Render" | tail -6
adb shell am start -n $P/.SettingsActivity >/dev/null; sleep 5; shot 05-app; tap "Ajustes"; tap "Girar el fondo con la brújula"; adb shell input keyevent BACK; adb shell input keyevent HOME; sleep 12; sens "quieto sin girar"
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime: |Mbgl .*(E|W)" | grep -v uiautomator | tail -100 > out/log.txt
grep -c "FATAL EXCEPTION" out/log.txt
true
