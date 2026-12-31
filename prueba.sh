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
adb shell am start -W -n $P/.SettingsActivity; sleep 15; shot 01-app

adb emu geo fix -58.3645 -34.6085; adb emu sensor set acceleration 0:6:7.8; adb emu sensor set magnetic-field 0:22:-20
estado(){ echo "== $1"; adb shell pidof $P; adb shell dumpsys wallpaper | grep -iE "mWallpaperComponent|mWallpaperInfo|mWhich|mNextWallpaper|ServiceInfo|isLockscreenLive|mEngine" | head -20; }
fijar(){ tap "Usar como fondo"; sleep 8; shot $1-vista; tap "Set wallpaper"; tap "Set"; sleep 1; shot $1-elegir; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | tr '\n' ' '; tap "$2"; sleep 3; adb shell input keyevent HOME; sleep 15; shot $1-inicio; estado $1; }
fijar 02 "Home screen"
adb shell am start -n $P/.SettingsActivity >/dev/null; sleep 5
fijar 03 "Home screen and lock screen"
adb shell input keyevent POWER; sleep 3; adb shell input keyevent POWER; sleep 5; shot 04-bloqueo; adb shell wm dismiss-keyguard; sleep 12; shot 05-desbloqueado; estado fin
adb logcat -d | grep -E "FATAL|mapavivo|MapaVivo|AndroidRuntime|WallpaperManagerService|WallpaperService|Presentation|DEBUG  :" | grep -v uiautomator | tail -250 > out/log.txt
grep -c "FATAL EXCEPTION" out/log.txt
true
