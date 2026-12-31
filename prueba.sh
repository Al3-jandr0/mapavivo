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
tap "Inclinar el mapa"; sleep 6; shot 02-3d
tap "Elegir estilo"; tap "VICE: ATARDECER"; sleep 6; shot 03-atardecer-3d; tap "VICE: NEÓN"; sleep 6; shot 04-neon-3d; tap "LEONIDA: PLAYA"; sleep 6; shot 05-playa-3d
tap "LEONIDA: MISIONES"; tap "Personalizar este estilo"; shot 06-editor
tap "Parques"; tap "Calles"; sleep 5; shot 07-sin-parques; tap "Calles"
adb shell input swipe 540 2100 540 1500 400; sleep 1; adb shell input swipe 540 2100 540 1500 400; sleep 1; shot 08-tamanos
adb shell input swipe 540 2100 540 1500 400; sleep 1; tap "Color: Edificios"; shot 09-color
tap "#ff7eb6"; sleep 5; shot 10-edificios-rosa
adb shell input swipe 540 2150 540 1500 400; sleep 1; tap "Listo"; sleep 2; shot 11-vuelta; adb shell input keyevent BACK; sleep 1
shot 12-app; tap "Usar como fondo"; sleep 9; shot 13-previa; tap "Set wallpaper"; tap "Home screen and lock screen"; adb shell input keyevent HOME; sleep 9; shot 14-fondo
adb shell "run-as com.pronectis.mapavivo cat shared_prefs/mapa_vivo.xml" | grep tweaks
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime: |Mbgl .*(E|W)" | tail -200 > out/log.txt
grep -c "FATAL EXCEPTION" out/log.txt
true
