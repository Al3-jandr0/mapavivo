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
adb install -r out/*.apk
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION; do adb shell pm grant $P android.permission.$p; done
adb emu geo fix -58.3645 -34.6085
adb logcat -c
adb shell am start -W -n $P/.SettingsActivity; sleep 30; shot 01-inicio
tap "Elegir estilo"; shot 02-estilos
for w in "VICE: ATARDECER" "VICE: NEÓN" "LEONIDA: PLAYA"; do tap "$w"; sleep 8; shot "03-${w##*: }"; done
adb shell input keyevent BACK; sleep 1
tap "Inclinar el mapa"; sleep 6; shot 04-3d
tap "Agregar lugar"; shot 05-mira
tap "Guardar acá"; shot 06-lugar
tap "Nombre (ej. Casa de Juan)"; adb shell input text Cafe; adb shell input keyevent BACK; sleep 1
tap "♥♥"; tap "Guardar lugar"; sleep 2; shot 07-guardado
tap "Ajustes"; shot 08-ajustes; adb shell input keyevent BACK; sleep 1
tap "Guardar imagen"; sleep 12; adb shell ls -l "/sdcard/Pictures/Mapa\ Vivo/"
tap "Usar como fondo"; sleep 15; shot 09-aplicar
tap "Set wallpaper"; shot 10-opciones
tap "Home and lock screens"; tap "Home screen and lock screen"; tap "Home screen"; adb shell input keyevent HOME; sleep 12; shot 11-fondo
adb logcat -d | grep -E "AndroidRuntime|MapaVivo|FATAL|Mbgl" | tail -80 > out/log.txt
adb shell dumpsys wallpaper | grep -i component > out/wallpaper.txt
true
