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
sens(){ echo "[$1]"; adb shell dumpsys sensorservice | grep "mapavivo.Compass |" ; adb shell top -b -n 2 -d 4 | grep mapavivo | tail -1; }
mag(){ adb emu sensor set magnetic-field $1; sleep 9; }
adb shell locksettings set-disabled false
adb emu geo fix -58.3645 -34.6085
sleep 2; shot 02-app
tap "Misiones"; shot 03-misiones; tap "Nueva misión"; tap "Qué hay que hacer (ej. Comprar café)"; adb shell input text Pagar%sla%sluz; adb shell input keyevent BACK; sleep 1; tap "Hoy"; shot 04-nueva; tap "♥♥♥"; tap "Guardar misión"; shot 05-lista
tap "Nueva misión"; tap "Qué hay que hacer (ej. Comprar café)"; adb shell input text Asado; adb shell input keyevent BACK; sleep 1; tap "📍  Marcar en el mapa"; tap "Guardar misión"; adb shell input swipe 700 1200 400 1300 600; sleep 2; shot 06-punto; tap "Guardar acá"; sleep 1; shot 07-marcada
tap "Misiones"; tap "Cumplir Comprar cafe"; shot 08-cumplida; adb shell input keyevent BACK; sleep 1
tap "Lugares importantes"; shot 09-lugares; adb shell input keyevent BACK; sleep 1
tap "Ajustes"; tap "Negocios en el mapa"; shot 10-negocios; adb shell input keyevent BACK; sleep 1
tap "Usar como fondo"; sleep 8; tap "Set wallpaper"; tap "Home screen and lock screen"; adb shell input keyevent HOME; sleep 8; shot 11-inicio
adb emu sensor status | grep -iE "accel|magn|rota|orient"
adb emu sensor set acceleration 0:0:9.81; mag 0:22:-20; shot 12-norte; mag -22:0:-20; shot 13-este; mag 0:-22:-20; shot 14-sur; sens quieto
adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 4; sens tapado; adb shell input keyevent HOME; sleep 2
adb shell input keyevent POWER; sleep 3; adb shell input keyevent POWER; sleep 5; shot 15-bloqueo; adb shell wm dismiss-keyguard; sleep 3; shot 16-desbloqueado
adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep _json
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime: |Mbgl .*(E|W)" | grep -v uiautomator | tail -100 > out/log.txt
grep -c "FATAL EXCEPTION" out/log.txt; grep -A12 "FATAL EXC\|MapaVivo" out/log.txt | head -40
true
