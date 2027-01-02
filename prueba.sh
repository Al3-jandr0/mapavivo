P=com.pronectis.mapavivo
shot(){ adb exec-out screencap -p > out/$1.png; }
tap(){ local i; for i in 1 2 3; do adb shell rm -f /sdcard/u.xml; rm -f u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml >/dev/null
 c=$(python3 - "$1" <<'Q'
import re,sys,os
if not os.path.exists('u.xml'): sys.exit()
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if re.search('(content-desc|text)="'+('[^"]*' if sys.argv[1][0]=='~' else '')+re.escape(sys.argv[1].lstrip('~^'))+('' if sys.argv[1][0]=='^' else '"'),n):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
Q
); [ -n "$c" ] && break; sleep 1; done; echo "tap $1 -> $c"; [ -n "$c" ] && adb shell input tap $c; sleep 2; }
seed(){ adb push -q $1 /data/local/tmp/p.xml; adb shell "run-as $P mkdir -p shared_prefs; run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml; run-as $P mkdir -p no_backup; run-as $P touch no_backup/primeros_pasos"; for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION; do adb shell pm grant $P android.permission.$p; done; }

python3 -c "
import struct,zlib
w,h=450,800; raw=b''.join(b'\0'+bytes(sum(([242,195,155] if (x-225)**2+(y-310)**2<10000 else [40,90+y//8,200] for x in range(w)),[])) for y in range(h))
c=lambda t,d: struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d))
open('cara.jpg','wb').write(b'\x89PNG\r\n\x1a\n'+c(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+c(b'IDAT',zlib.compress(raw))+c(b'IEND',b''))"
APK=out/app-debug.apk; [ "$MODO" = viejo ] && APK=viejo.apk
adb root >/dev/null; adb wait-for-device; adb shell settings put global hide_error_dialogs 1; tap "Wait"
[ "$MODO" != ver ] && sed -i 's#<map>#<map><string name="motion">QUIETO</string><boolean name="parallax" value="false" />#' p.xml; adb install $APK >/dev/null; seed p.xml; adb logcat -c; adb logcat -G 4M
adb emu geo fix -58.3645 -34.6085 >/dev/null; adb emu sensor set acceleration 0:6:7.8 >/dev/null; adb emu sensor set magnetic-field 0:22:-20 >/dev/null
cpu(){ echo "[cpu $1]"; adb shell top -b -n 2 -d 4 | grep mapavivo | tail -1; }
abrir(){ adb shell am start -n $P/.SettingsActivity >/dev/null 2>&1; sleep $1; }
fijar(){ abrir 5; tap "Usar como fondo"; sleep 2; tap "Elegirlo otra vez (inicio o bloqueo)"; sleep 4; [ -n "$1" ] && shot $1-vista; tap "Set wallpaper"; tap "$2"; adb shell input keyevent HOME; sleep 6; [ -n "$1" ] && shot $1-inicio; echo "pid $(adb shell pidof $P)"; adb shell dumpsys wallpaper | grep mWallpaperComponent | head -1; }
frente(){ echo "[al frente $1]"; adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"; }
datos(){ adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -oE 'name="(world|zoom|places_json|missions_json|clock[a-z_]*|tilt[a-z0-9_]*|wall_bus_stops)"[^/]{0,120}' ; }
baja(){ adb shell input swipe 540 1900 540 1000 900; sleep 3; }
inicio(){ tap "Usar como fondo"; sleep 6; tap "Set wallpaper"; tap "Home screen and lock screen"; adb shell input keyevent HOME; sleep 20; }
seek(){ adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml; python3 - "$1" "$2" <<'Q'
import re,sys
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if 'content-desc="%s"'%sys.argv[1] in n and 'SeekBar' in n:
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print(int(a[0]+45+(a[2]-a[0]-90)*float(sys.argv[2])),(a[1]+a[3])//2); break
Q
 }
H=$P/.HomeActivity
mundo(){ python3 - $1 ${2:-16.3} ${3:--34.6045} ${4:--58.3815} <<'Q'
import sys,re,struct
s=open('p.xml').read(); s=re.sub(r'<float name="zoom"[^>]*/>|<long name="last_l(at|on)"[^>]*/>|<string name="world">[^<]*</string>','',s)
f=lambda v: struct.unpack('>q',struct.pack('>d',float(v)))[0]
open('n.xml','w').write(s.replace('<map>','<map><string name="world">%s</string><float name="zoom" value="%s" /><boolean name="tilt3d" value="true" /><long name="last_lat" value="%d" /><long name="last_lon" value="%d" />'%(sys.argv[1],sys.argv[2],f(sys.argv[3]),f(sys.argv[4])),1))
Q
 adb emu geo fix ${4:--58.3815} ${3:--34.6045} >/dev/null; seed n.xml; }
quien(){ echo "[inicio $1] $(adb shell dumpsys role | grep -A4 'role.HOME' | grep -m1 holders) $(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1)"; }
if [ "$MODO" = inicio ]; then
 quien antes; abrir 10; tap "Ajustes"; tap "Dock"; tap "Pantalla de inicio"; shot 00-panel; tap "Usarlo como mi inicio"; sleep 5; shot 01-pedido; frente pedido; adb logcat -d | grep -iE "RequestRole|RoleController|PermissionController|ROLE" | tail -25; tap "Mapa Vivo"; tap "Set as default"; sleep 3; quien despues
 adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; quien forzado
 adb shell input keyevent HOME; sleep 14; frente home; shot 02-inicio
 adb shell input swipe 300 1200 700 1500 400; sleep 3; shot 03-movido; tap "Volver a mi ubicación"; sleep 2
 adb shell input tap 320 1060; sleep 2; shot 04-negocio; adb shell input keyevent BACK; sleep 1
 tap "Todas las apps"; sleep 1; shot 05-apps; tap "Buscar app"; adb shell input text "ca"; sleep 2; shot 06-busca; adb shell input keyevent BACK; adb shell input keyevent BACK; sleep 1
 adb shell input swipe 1000 1500 1000 1500 900; sleep 2; shot 07-menu; adb shell input keyevent BACK; sleep 1
 tap "Todas las apps"; tap "Calendar"; sleep 4; frente app; adb shell input keyevent HOME; sleep 3; frente vuelta; shot 08-vuelta
 cpu quieto; adb shell input keyevent POWER; sleep 3; adb shell input keyevent POWER; adb shell wm dismiss-keyguard; sleep 4; shot 09-desbloqueo; frente desbloqueo
 abrir 4; tap "Ajustes"; tap "Dock"; tap "Pantalla de inicio"; shot 10-panel; tap "Volver a mi inicio de antes"; sleep 5; shot 11-antes; quien vuelto; frente vuelto
elif [ "$MODO" = orden ]; then
 lado(){ echo "[costado $1] $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep side_apps | grep -oE '[a-zA-Z.]+(\\\\)?/' | tr '\n' ' ')"; }
 adb shell pm enable --user 0 $H; abrir 6; tap "Ajustes"; tap "Dock"; tap "Pantalla de inicio"; tap "Usarlo como mi inicio"; sleep 3; tap "Mapa Vivo"; tap "Set as default"; adb shell input keyevent HOME; sleep 12; quien puesto
 largo(){ adb shell input swipe $1 $1 900; sleep 2; }
 largo "967 1430"; shot 00-menu; tap "Bajar"; lado bajar; shot 01-bajar; largo "967 1430"; tap "Sacar del inicio"; lado sacar
 tap "Todas las apps"; largo "166 454"; shot 02-poner; tap "Poner en el inicio"; lado poner; shot 03-lista; adb shell input keyevent BACK; sleep 1; shot 04-puesta
 adb shell input swipe 540 900 540 900 900; sleep 2; shot 05-mapa; adb shell input keyevent BACK; sleep 1
 adb shell input tap 400 2190; sleep 6; shot 06-misiones; frente misiones; adb shell input keyevent HOME; sleep 2
 adb shell input tap 540 200; sleep 4; frente reloj; adb shell input keyevent HOME; sleep 10; shot 07-inicio
 for n in 1 2; do adb shell am crash $P; sleep 5; echo "caida $n: $(adb shell run-as $P cat shared_prefs/inicio.xml | grep intentos)"; done; adb shell input keyevent HOME; sleep 4; shot 08-seguro; frente seguro; quien seguro
 tap "Probar con el mapa"; sleep 10; shot 09-mapa
elif [ "$MODO" = hora ]; then
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15; quien puesto
 adb shell input tap 540 200; sleep 8; frente reloj; shot 00-alarmas; adb logcat -d | grep SHOW_ALARMS | tail -2; adb shell input keyevent HOME; sleep 10; frente casa
 for n in 1 2; do adb shell am crash $P; sleep 5; done; tap "Mapa Vivo"; tap "Always"; tap "ALWAYS"; sleep 5; shot 01-seguro; frente seguro
 tap "Probar con el mapa"; sleep 10; shot 02-mapa; adb shell input keyevent HOME; sleep 2; quien final
elif [ "$MODO" = iconos ] || [ "$MODO" = iconosdia ]; then
 [ "$MODO" = iconosdia ] && { adb shell am force-stop $P; sed 's/leonida_noche/leonida_misiones/' p.xml > q.xml; seed q.xml; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15; shot 00-inicio
 menu(){ adb shell input swipe 540 1150 540 1150 900; sleep 2; }
 menu; shot 01-menu; tap "Íconos de las apps"; shot 02-panel; tap "Paleta"; shot 03-acento; tap "Colores"; shot 04-colores; tap "También en la lista de todas las apps"; adb shell input keyevent BACK; sleep 1
 tap "Todas las apps"; sleep 2; shot 05-lista; adb shell input keyevent BACK; sleep 1; menu; tap "Íconos de las apps"; tap "Mapa"; adb shell input keyevent BACK; sleep 1
 adb shell input swipe 975 1420 975 1420 900; sleep 2; tap "Cambiar ícono"; shot 06-elegir; tap "Color 1"; tap "Auto y taxi"; shot 07-elegido; tap "Su silueta"; shot 08-silueta; adb shell input keyevent BACK; sleep 1; shot 09-queda
 adb shell input swipe 540 200 540 200 900; sleep 2; shot 10-reloj; tap "Fecha"; sleep 1; shot 11-fecha; tap "Chico"; sleep 1; shot 12-costado; tap "Gigante"; sleep 1; adb shell input keyevent BACK; sleep 1; shot 13-gigante
 adb shell input tap 200 350; sleep 6; frente alarmas; adb shell input keyevent HOME; sleep 3; adb shell am force-stop $P; adb shell input keyevent HOME; sleep 12; shot 14-reinicio; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -E "icon|clock_"
 abrir 4; tap "Ajustes"; baja; tap "Reloj del inicio"; sleep 1; shot 15-ajustes
elif [ "$MODO" = entrenar ] || [ "$MODO" = corte ]; then
 J=0; anda(){ for k in $(seq 1 $1); do J=$((J+1)); adb emu geo fix $(python3 -c "
import math,sys
j=$J; a=j*0.02
print('%.6f %.6f'%(-58.3645+0.0045*math.sin(a),-34.6085+0.0036*(1-math.cos(a))))") >/dev/null; sleep 0.8; done; }
 vivo(){ echo "[vivo $1] $(adb shell "run-as $P cat files/salida_en_curso.json" | cut -c1-110) servicio: $(adb shell dumpsys activity services $P | grep -c 'TrackService.*}$') $(adb shell dumpsys activity services $P | grep -m1 -o 'isForeground=[a-z]*')"; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 10
 tap "Todas las apps"; shot 00-lista; tap "Entrenar"; sleep 2; tap "Salidas"; sleep 1; shot 01-entrenar; tap "Bici"; adb shell input tap $(seek Kilómetros 0.0333); sleep 1; shot 01b-meta; tap "Empezar"; tap "Allow"; sleep 4; frente corrida; anda 20; shot 02-vivo; vivo 1
fi
if [ "$MODO" = entrenar ]; then
 adb shell input keyevent HOME; sleep 2; shot 03a-tarjeta; anda 5; frente casa; shot 03b-tarjeta; anda 8; shot 03c-tarjeta; adb shell cmd statusbar expand-notifications; sleep 2; shot 04-aviso; adb shell cmd statusbar collapse; sleep 1
 adb shell input keyevent POWER; anda 25; vivo apagada; adb shell input keyevent POWER; adb shell wm dismiss-keyguard; sleep 5; adb shell input tap 400 2190; sleep 3; frente tarjeta; shot 05a-vuelve; anda 8; shot 05b-vuelve; anda 8; shot 05c-vuelve; adb logcat -d | grep -iE "salida:|mbgl" | tail -30
 tap "Pausar"; shot 06-pausa; anda 8; vivo pausa; tap "Seguir"; anda 60; vivo final; shot 07-meta; tap "Terminar"; shot 08-pregunta; tap "Terminar y guardar"; sleep 4; shot 09-resumen; tap "Listo"; sleep 2; frente listo
 tap "Historial"; sleep 1; shot 10-historial; tap "~km"; sleep 4; shot 11-salida
 adb shell "run-as $P cat shared_prefs/entrenar.xml; run-as $P ls -l files/salidas" | cut -c1-900
elif [ "$MODO" = corte ]; then
 pid=$(adb shell pidof $P); adb shell "run-as $P kill -9 $pid"; sleep 6; echo "pid $pid -> $(adb shell pidof $P)"; vivo cortada; anda 15; vivo sigue
 adb shell input keyevent HOME; sleep 8; shot 03-tarjeta; adb shell input tap 400 2190; sleep 4; shot 04-abre; anda 10; vivo anda; shot 05-anda
 adb shell input keyevent HOME; adb shell input keyevent HOME; sleep 1; pid=$(adb shell pidof $P); adb shell am force-stop $P; sleep 2; adb shell input keyevent HOME; sleep 10; shot 06-forzada; adb shell input tap 400 2190; sleep 4; shot 07-pausada; tap "Seguir"; anda 10; vivo retomada; shot 08-retomada; tap "Terminar"; tap "Descartar, no la guardes"; sleep 2; vivo descartada; frente fin
elif [ "$MODO" = relojapp ]; then
 C=$P/.ClockActivity; R=/data/user_de/0/$P/shared_prefs/reloj.xml; cj(){ echo "[$1] $(adb shell "run-as $P cat $R" | sed 's/&quot;/"/g' | grep -E 'alarmas|tempor' | cut -c1-600)"; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15
 adb shell input tap 540 250; sleep 3; frente reloj; tap "Nueva alarma"; tap "Nombre (opcional)"; adb shell input text "Gimnasio"; sleep 1; shot 00-teclado; adb shell input keyevent BACK; sleep 1; adb shell input swipe 300 900 300 700 300; sleep 2; tap "Guardar"; sleep 2; shot 01-permiso; cj rueda; tap "~t allow"; sleep 1; shot 02-aviso
 adb shell input keyevent HOME; sleep 3; shot 03-inicio; tap "Todas las apps"; sleep 2; shot 04-lista; tap "Reloj"; sleep 2; frente lista; adb shell input tap 945 890; sleep 1; cj apagada; echo "[próxima] $(adb shell dumpsys alarm | grep -A2 'Next alarm clock information' | tr '\n' ' ' | cut -c1-200)"; shot 05-apagada; adb shell input tap 945 750; sleep 1; cj prendida
 adb shell pm grant $P android.permission.POST_NOTIFICATIONS; tap "Temporizador"; tap "1 min"; adb shell input swipe 200 1020 200 1100 300; sleep 1; tap "1 min"; tap "Empezar"; cj timer; adb shell input keyevent HOME; adb shell input keyevent POWER; sleep 62; shot 06-termina; frente termina; adb shell input tap 540 1902; sleep 2; cj listo; adb shell dumpsys activity services $P | grep -c RingService
 adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; adb shell am start -n $C; sleep 2; tap "Alarmas"; adb shell input tap 300 750; sleep 2; shot 07-editar; tap "Borrar alarma"; sleep 1; shot 08-borrada; cj borrada
 abrir 4; tap "Ajustes"; tap "Reloj del inicio"; sleep 1; shot 09-ajustes; tap "Abrir alarmas y temporizador"; sleep 2; frente ajustes
elif [ "$MODO" = boton ]; then
 C=$P/.ClockActivity; st(){ echo "[abre $1]"; adb logcat -d | grep -E "START u0.*ClockActivity" | tail -2 | cut -c1-260; }
 bo(){ tap "Ajustes"; tap "Reloj del inicio"; tap "Abrir alarmas y temporizador"; sleep 5; frente $1; st $1; shot $1; }
 abrir 12; bo 00-solo; adb shell input keyevent BACK; sleep 2; frente atras; adb shell input keyevent BACK; adb shell input keyevent BACK
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15; adb shell input tap 540 250; sleep 4; frente inicio; adb shell input keyevent HOME; sleep 3; abrir 8; bo 01-coninicio
 for k in 1 2 3 4 5 6 7 8; do adb shell input keyevent HOME; sleep 3; adb shell input tap 540 250; sleep 3; done; frente vueltas; adb shell input keyevent HOME; sleep 4; frente casa; shot 02-casa
 tap "Todas las apps"; tap "Entrenar"; sleep 4; frente entrenar; adb shell input keyevent HOME; sleep 2; abrir 6; frente ajustes; adb shell input keyevent HOME; sleep 3; tap "Todas las apps"; tap "Entrenar"; sleep 4; frente entrenar-otra
 adb shell input keyevent BACK; sleep 2; frente atras-entrenar; tap "Todas las apps"; tap "Reloj"; sleep 4; frente reloj-otra; adb shell input keyevent BACK; sleep 2; frente atras-reloj
elif [ "$MODO" = vueltas ]; then
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15
 for w in 2 3 3 6 6 3 3 6; do adb shell input keyevent HOME; sleep $w; echo "espera $w"; frente antes; adb shell input tap 540 250; sleep 2; frente "2s"; sleep 3; frente "5s"; done; adb logcat -d | grep -E "START u0.*mapavivo|app switch|Skipped|ANR in" | tail -40 | cut -c1-220
elif [ "$MODO" = avion ] || [ "$MODO" = peso ]; then
 peso(){ echo "[guardado $1] $(adb shell "run-as $P ls -l no_backup files cache" | grep -E 'db|mapa' | tr -s ' ' | cut -d' ' -f5,8 | tr '\n' ' ')"; }
 baje(){ for k in $(seq 1 $1); do sleep 5; adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; L=$(adb shell cat /sdcard/u.xml | grep -oE 'text="(Guardado:|[0-9]+ de |Llegaste|Se cort)[^"]*"' | tr '\n' ' '); [ $((k%4)) = 1 ] && echo "$(date +%T) $L"; case "$L" in *Guardado*|*Llegaste*|*"Se cort"*) break;; esac; done; echo "$(date +%T) $L"; }
 av(){ adb shell cmd connectivity airplane-mode $1; adb shell svc wifi $2; adb shell svc data $2; sleep 5; echo "[red] $(adb shell dumpsys connectivity | grep -m1 'Active default network')"; }
 if [ "$MODO" = peso ]; then
  adb emu geo fix -58.4370 -34.6080; abrir 15; adb emu geo fix -58.4371 -34.6080; sleep 5; tap "Ajustes"; tap "Mapa"; tap "Mapa sin internet"; tap "10 km"; tap "Descargar"; baje 40; shot 00-10km; peso 10km
  tap "25 km"; tap "Sumar esta zona"; baje 50; shot 01-25km; peso 25km; tap "Seguir"; baje 24; shot 02-seguir; peso seguir
 else
  abrir 12; tap "Ajustes"; shot 00-ajustes; tap "Mapa sin internet"; sleep 1; shot 01-panel; tap "5 km"; tap "Descargar"; sleep 1; shot 02-bajando; baje 40; shot 03-listo; peso 5km
  adb shell am force-stop $P; adb shell "run-as $P rm -rf files/mbgl-offline.db files/mbgl-offline.db-wal files/mbgl-offline.db-shm cache/teselas"; peso limpio; av enable disable
  abrir 12; shot 04-sinred; tap "Ajustes"; sleep 1; shot 05-ajustes; adb shell input keyevent BACK; tap "Elegir estilo"; tap "LEONIDA: DÍA"; sleep 5; adb shell input keyevent BACK; sleep 1; shot 06-otro
  adb shell pm enable --user 0 $H; fijar 07 "Home screen and lock screen"; sleep 10; shot 08-fondo
  adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 14; shot 09-inicio; adb shell input tap 655 1175; sleep 3; shot 10-toque; adb shell input keyevent BACK; adb shell input swipe 300 1200 700 1500 300; sleep 5; shot 11-movido
  adb shell input swipe 200 1100 900 1100 150; adb shell input swipe 200 1100 900 1100 150; adb shell input swipe 200 1100 900 1100 150; adb shell input swipe 200 1100 900 1100 150; adb shell input swipe 200 1100 900 1100 150; sleep 6; shot 12-lejos
  av disable enable; sleep 12; shot 13-vuelve; abrir 6; tap "Ajustes"; tap "~guardados"; sleep 2; tap "Borrar"; sleep 3; shot 14-borrado; peso borrado
  adb logcat -d | grep -iE "mbgl|MapaVivo" | grep -viE "shader|AppsFilter|Accessibility|avc" | tail -40 | cut -c1-220
 fi
elif [ "$MODO" = corteavion ]; then
 av(){ adb shell cmd connectivity airplane-mode $1; adb shell svc wifi $2; adb shell svc data $2; sleep 5; echo "[red] $(adb shell dumpsys connectivity | grep -m1 'Active default network')"; }
 abrir 12; tap "Ajustes"; tap "Mapa"; tap "Mapa sin internet"; tap "25 km"; tap "Descargar"; sleep 1; tap "Frenar"; sleep 3; shot 00-frenado
 tap "Seguir"; adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; adb shell svc data disable; sleep 30; shot 01-cortado; sleep 40; shot 02-cortado
 av disable enable; sleep 8; tap "Seguir"; sleep 40; shot 03-completo; tap "Actualizar"; sleep 2; shot 04-actualiza; sleep 35; shot 05-actualizado
 av enable disable; adb shell am force-stop $P; adb shell "run-as $P rm -rf files/mbgl-offline.db files/mbgl-offline.db-wal files/mbgl-offline.db-shm"
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 14; adb shell input tap 320 1057; sleep 3; shot 06-negocio; adb shell input keyevent BACK
 tap "Todas las apps"; tap "Entrenar"; sleep 2; tap "Bici"; tap "2 km"; tap "Empezar"; tap "Allow"; sleep 8; shot 07-entrenar; adb shell input keyevent HOME
 adb shell am force-stop $P; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -v 'name="world"' | sed 's#<map>#<map><string name="world">SKYRIM</string>#' > p2.xml; adb push -q p2.xml /data/local/tmp/p.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; abrir 14; shot 08-relieve
 adb logcat -d | grep -E "W MapaVivo" -A3 | tail -12
elif [ "$MODO" = correred ] || [ "$MODO" = correavion ]; then
 if [ "$MODO" = correavion ]; then abrir 12; tap "Ajustes"; tap "Mapa"; tap "Mapa sin internet"; tap "5 km"; tap "Descargar"; sleep 25; shot 00-listo
 adb shell am force-stop $P; adb shell "run-as $P rm -rf files/mbgl-offline.db files/mbgl-offline.db-wal files/mbgl-offline.db-shm"; adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; adb shell svc data disable; sleep 5; echo "[red] $(adb shell dumpsys connectivity | grep -m1 'Active default network')"; fi
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 10
 tap "Todas las apps"; tap "Entrenar"; sleep 2; tap "Bici"; tap "2 km"; tap "Empezar"; tap "Allow"; sleep 8; shot 01-a8; sleep 12; shot 02-a20
 for k in $(seq 1 15); do adb emu geo fix $(python3 -c "print('%.6f -34.6085'%(-58.3645-$k*0.0002))") >/dev/null; sleep 1; done; shot 03-moviendo; sleep 10; shot 04-despues
 adb logcat -d | grep -iE "mbgl|W MapaVivo" | grep -viE "shader|successful" | cut -c1-230 | tail -40
 adb shell input keyevent HOME; sleep 1; adb shell am force-stop $P; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | sed 's#leonida_noche#skyrim#' > p2.xml; adb push -q p2.xml /data/local/tmp/p.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; abrir 14; shot 05-relieve
elif [ "$MODO" = ficha ] || [ "$MODO" = fichacopia ]; then
 fi_(){ echo "[ficha $1] $(adb shell "run-as $P cat shared_prefs/ficha.xml" | sed 's/&quot;/"/g' | tr -d '\n' | python3 -c "
import sys,re,json
t=sys.stdin.read(); m=re.search(r'name=.ganado.>(.*?)</string>',t); g=json.loads(m.group(1)) if m else []
print('respeto',sum(x['r'] for x in g),'pagos',len(g),'ult',[(x['n'],x['r'],x['st']) for x in g[-2:]],re.findall(r'name=.(nacimiento|nombre_[A-Z]+).>([^<]*)',t))")"; }
 python3 - <<'Q'
import html,json,time
now=int(time.time()*1000); D=86400000
runs=[{"id":now-k*7*D-3600000,"k":"CORRER","s":1800,"m":5020,"g":5000,"km":[350,360]} for k in range(4,12)]+[{"id":now-5*D,"k":"CAMINAR","s":300,"m":600,"g":0,"km":[]}]
gym=[{"id":now-k*7*D//3-7200000,"n":"Piernas","s":2400,"h":12,"v":900} for k in range(36)]+[{"id":now-D,"n":"Corta","s":300,"h":2,"v":0,"l":[{"n":"Remo raro","m":"ESPALDA","s":[[10,22.5],[8,22.5]]}]}]
print('[esperado] respeto',8*35+36*30,'fuerza',round(100*(1-.985**36)))
open('e.xml','w').write('<map><string name="salidas">%s</string><string name="gimnasio">%s</string></map>'%(html.escape(json.dumps(runs)),html.escape(json.dumps(gym))))
Q
 adb push -q e.xml /data/local/tmp/e.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/entrenar.xml' < /data/local/tmp/e.xml"
 CUMPLE=$(python3 -c "
import datetime as d; t=d.date.today()-d.timedelta(days=2); print(f'{t.day}/{t.month}/{t.year-30}')")
 abrir 12; tap "Ajustes"; shot 00-ajustes; tap "Perfil"; sleep 3; shot 01-sin-fecha; fi_ inicio; tap "Poner mi fecha de nacimiento"; sleep 1; tap "Nacimiento: día/mes/año"; adb shell input text "31/2/1990"; tap "Guardar"; sleep 1; shot 02-fecha-mala
 for k in $(seq 1 10); do adb shell input keyevent 67; done; adb shell input text "$CUMPLE"; tap "Guardar"; sleep 1; shot 03-ficha; adb shell input swipe 500 1800 500 500 300; sleep 1; shot 04-abajo; adb shell input swipe 500 600 500 2000 300; fi_ fecha
 if [ "$MODO" = ficha ]; then
  tap "Resistencia"; sleep 1; shot 05-detalle; adb shell input keyevent BACK; sleep 1
  abrir 4; tap "Misiones"; sleep 1; shot 06-misiones; tap "Nueva misión"; sleep 1; tap "Qué hay que hacer (ej. Comprar café)"; adb shell input text "Estudiar"; adb shell input keyevent BACK; sleep 1; tap "~+50"; tap "Concentración"; shot 07-nueva; baja; tap "Guardar misión"; sleep 1; shot 08-lista; tap "Cumplir Estudiar"; tap "Cumplida"; sleep 1; shot 09-cumplida; fi_ cumplida
  tap "Reabrir"; sleep 1; fi_ reabierta; tap "Cumplida"; sleep 1; fi_ otravez; tap "Borrar las cumplidas"; sleep 1; fi_ borradas; adb shell input keyevent BACK
  adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 14; shot 10-inicio; tap "Todas las apps"; sleep 2; shot 11-apps; tap "Perfil"; sleep 2; shot 12-ficha
  adb shell input keyevent HOME; sleep 2; tap "Todas las apps"; tap "Entrenar"; sleep 2; baja; baja; shot 13-entrenar; tap "Corta"; sleep 1; shot 14-borrar; adb shell input keyevent BACK; tap "Piernas"; sleep 1; shot 15-borrar; tap "Borrar del historial"; sleep 1; fi_ gimnasio-borrado
 else
  fo_(){ echo "[foto $1] $(adb shell run-as $P md5sum files/ficha.jpg 2>&1 | cut -c1-32)"; }; adb push -q cara.jpg /data/local/tmp/c.jpg; adb shell "run-as $P sh -c 'cat > files/ficha.jpg' < /data/local/tmp/c.jpg"; fo_ antes; tap "Calle"; sleep 1; tap "Calle"; for k in 1 2 3 4 5 6; do adb shell input keyevent 67; done; adb shell input text "Mandados"; tap "Guardar nombre"; sleep 1; fi_ nombre
  mas_(){ echo "[mas $1] $(adb shell "run-as $P cat shared_prefs/ficha.xml" | sed 's/&quot;/"/g' | tr -d '\n' | grep -oE 'name="(cuerpo|historias|contratos)">[^<]*' | cut -c1-330)"; }
  adb shell am start -n $P/.PlayerActivity >/dev/null 2>&1; sleep 4; baja; baja; tap "Altura: sin anotar"; sleep 1; adb shell input text "175"; tap "Listo"; sleep 1; shot 04b-medidas; adb shell am start -n $P/.MissionsActivity >/dev/null 2>&1; sleep 3; tap "Historias"; baja; adb shell input swipe 540 1500 540 900 300; sleep 2; tap "La banda"; tap "Empezar la historia"; mas_ antes
  abrir 4; tap "Ajustes"; tap "Avanzada"; tap "Copia de seguridad"; sleep 1; shot 05-copia; tap "Guardar una copia"; sleep 4; tap "SAVE"; tap "Save"; sleep 3
  adb shell am force-stop $P; adb shell "run-as $P rm -f files/ficha.jpg shared_prefs/ficha.xml shared_prefs/entrenar.xml"; fi_ borrado; fo_ borrada; abrir 10; tap "Ajustes"; tap "Avanzada"; tap "Copia de seguridad"; sleep 1; tap "Recuperar una copia"; sleep 4; shot 06-elegir; adb shell input tap 294 900; sleep 3; shot 07-pregunta; tap "RECUPERAR"; tap "Recuperar"; sleep 3; fi_ recuperada; mas_ recuperada; fo_ recuperada; echo "[series] $(adb shell "run-as $P cat shared_prefs/entrenar.xml" | grep -o 'Remo raro.\{60\}')"; tap "Ajustes"; tap "Perfil"; sleep 2; shot 08-ficha
 fi
elif [ "$MODO" = misiones ]; then
 python3 - <<'Q'
import json,html,datetime as d
T=d.date.today(); D=lambda n:str(T+d.timedelta(days=n))
ms=[{"id":1,"t":"Comprar cafe","p":1,"done":False},{"id":2,"t":"Entregar el trabajo practico de la facultad","p":3,"done":False,"due":D(0),"st":"CONCENTRACION"},{"id":3,"t":"Renovar el carnet","p":2,"done":False,"due":D(-2)},{"id":4,"t":"Cena con amigos","p":2,"done":False,"due":D(1),"st":"CARISMA"},{"id":5,"t":"Lavar el auto","p":1,"done":True,"due":D(-1)}]
al=[1,2,3,4,5,6,7]
hs=[{"id":1000000000001,"t":"Leer 20 minutos","p":1,"st":"CONCENTRACION","de":D(-10),"dias":al,"mes":0,"h":[D(-1),D(-2),D(-3)],"s":[]},
{"id":1000000000002,"t":"Ir al gimnasio","p":2,"st":"FUERZA","de":D(-10),"dias":[(T-d.timedelta(days=1)).isoweekday()],"mes":0,"h":[],"s":[]}]
s=open('p.xml').read(); s=s.replace('<map>','<map><string name="missions_json">%s</string><string name="routines_json">%s</string>'%(html.escape(json.dumps(ms)),html.escape(json.dumps(hs))),1)
open('m.xml','w').write(s)
Q
 adb shell am force-stop $P; seed m.xml; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3
 ve(){ adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | python3 -c "
import sys,re,html,json
t=sys.stdin.read()
for k in ('missions_json','routines_json'):
    m=re.search('name=\"%s\">(.*?)</string>'%k,t,re.S); print('[$1]',k,[(x['t'],x.get('due'),x.get('done'),x.get('dias'),x.get('mes'),x.get('h'),x.get('s')) for x in json.loads(html.unescape(m[1]))] if m else None)"; }
 mm(){ adb shell am start -n $P/.MissionsActivity >/dev/null 2>&1; sleep 4; }
 adb shell input keyevent HOME; sleep 12; shot 00-inicio; mm; shot 01-semana; tap "Cumplir Leer 20 minutos"; ve cumple; tap "Cumplir Entregar el trabajo practico de la facultad"; shot 02-cumplidas
 tap "Ir al gimnasio"; shot 03-editar; tap "Saltear"; ve saltea; shot 04-salteada
 tap "Mes"; shot 05-mes; tap "Siguiente"; shot 06-mes2; tap "Rutinas"; shot 07-rutinas; tap "Todas"; shot 08-todas
 tap "Semana"; tap "Sugeridas"; shot 09-sugeridas; tap "Calle"; tap "Pagar las cuentas"; shot 10-mensual; tap "Repetir: Día 10"; shot 11-repetir; tap "Por semana"; shot 12-semanal; tap "lun, elegido"; tap "Guardar"; ve creada; shot 13-creada
 tap "Nueva misión"; tap "Qué hay que hacer"; adb shell input text "Prueba"; sleep 1; shot 14-teclado; adb shell input keyevent BACK; sleep 1; shot 14-nueva; tap "Cuándo: Sin fecha"; tap "Mañana"; tap "Dónde: Sin lugar"; tap "Marcar en el mapa"; shot 15-donde; tap "Guardar"; sleep 8; shot 16-mapa; tap "Cancelar"; sleep 2; shot 17-vuelta; ve punto
 adb shell input keyevent HOME; sleep 4; shot 18-inicio
elif [ "$MODO" = botones ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 4; adb shell pm enable --user 0 $H
 ins(){ echo "[ventana $1]"; adb shell dumpsys window windows | grep -A40 "Window #.*mapavivo" | grep -E "Window #|fitTypes|mAttrs|frame=|Requested w" | head -12 | cut -c1-260; adb shell dumpsys window | grep -m2 -iE "type=navigationBars" | cut -c1-160; }
 adb shell am start -n $P/.MissionsActivity >/dev/null 2>&1; sleep 5; shot 00-misiones; tap "Sugeridas"; sleep 1; shot 01-fuerza; ins sugeridas
 for s in Resistencia Concentración Carisma Calle; do tap "$s"; shot 02-$s; done; ins calle; adb shell input swipe 540 2000 540 1500 300; sleep 1; shot 03-deslizada; tap "Pagar las cuentas"; shot 04-editor; tap "Repetir: Día 10"; shot 05-repetir; adb shell input keyevent BACK; sleep 1
 tap "Nueva misión"; tap "Qué hay que hacer"; sleep 1; shot 06-teclado; adb shell input keyevent BACK; sleep 1; shot 07-sin-teclado; adb shell input keyevent BACK; sleep 1
 adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 14; shot 08-inicio; adb shell input swipe 540 1000 540 1000 900; sleep 2; shot 09-menu
elif [ "$MODO" = gimnasio ] || [ "$MODO" = gimnasio2 ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 python3 - <<'Q'
import html,json,time
now=int(time.time()*1000); D=86400000
s=lambda n,*x:{"n":n,"s":[list(a) for a in x]}
g=[{"id":now-9*D,"n":"Torso","s":2400,"h":9,"v":900,"l":[s("Press de banca",(10,40),(9,40),(8,40)),s("Jalón al pecho",(12,35),(12,35),(12,35)),s("Plancha",(30,0),(35,0))],"ru":5},
{"id":now-3*D,"n":"Torso","s":2400,"h":9,"v":900,"l":[s("Press de banca",(12,40),(12,40),(12,40)),s("Jalón al pecho",(12,35),(10,37.5),(9,37.5))],"ru":5},{"id":now-20*D,"n":"Cuerpo completo","s":1900,"h":8,"v":300}]
r=[{"id":5,"n":"Torso","e":[{"n":"Press de banca","s":3,"r":8,"kg":40,"d":90,"t":12},{"n":"Jalón al pecho","s":3,"r":8,"kg":37.5,"d":90,"t":12},{"n":"Plancha","s":2,"r":30,"kg":0,"d":60,"t":60}]},
{"id":6,"n":"Cuerpo completo","e":[{"n":"Sentadillas","s":3,"r":10,"kg":0,"d":90},{"n":"Remo","s":3,"r":10,"kg":12.5,"d":90},{"n":"Plancha (segundos)","s":3,"r":30,"kg":0,"d":60}]}]
open('e.xml','w').write('<map><string name="gimnasio">%s</string><string name="rutinas">%s</string></map>'%(html.escape(json.dumps(g)),html.escape(json.dumps(r))))
Q
 adb push -q e.xml /data/local/tmp/e.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/entrenar.xml' < /data/local/tmp/e.xml"
 sg(){ adb shell input tap 892 2130; sleep 2; }
 ga(){ echo "[$1] $(adb shell "run-as $P cat shared_prefs/entrenar.xml" | python3 -c "
import sys,re,html,json
t=sys.stdin.read()
for k in ('gimnasio','rutinas','rutina_en_curso'):
    m=re.search('name=\"%s\">(.*?)</string>'%k,t,re.S); v=json.loads(html.unescape(m[1])) if m else None
    if k=='rutina_en_curso': print(k, v and (v['e'],[x['s'] for x in v['l']],[e['n'] for e in v['r']['e']]))
    elif k=='rutinas': print(k,[(x['n'],[(e['n'],e['s'],e['r'],e.get('t'),e['kg']) for e in x['e']]) for x in v or []])
    else: print(k,len(v or []),(v or [None])[-1])")"; }
 if [ "$MODO" = gimnasio2 ]; then adb shell am start -n $P/.TrainActivity >/dev/null 2>&1; sleep 5; tap "Gimnasio"; tap "Nueva rutina"; tap "Agregar ejercicio"; tap "Buscar o escribir otro"; adb shell input text "remoraro"; sleep 2; tap "Espalda"; shot 27-buscar; tap "^Agregar «"; sleep 1; shot 28-propio; tap "Agregar ejercicio"; sleep 1; tap "^Press de banca"; sleep 1; shot 28b-dos; tap "^Press de banca"; sleep 1; shot 29-editar; tap "Más repeticiones, desde"; tap "Subir"; sleep 1; tap "Nombre (ej. Piernas)"; adb shell input text "Propia"; sleep 1; shot 30-rutina; tap "Guardar rutina"; sleep 1; ga propia; shot 31-lista
 exit 0
 else
 adb shell am start -n $P/.TrainActivity >/dev/null 2>&1; sleep 5; shot 00-salidas; tap "Gimnasio"; shot 01-gimnasio; tap "Ver series por músculo"; shot 02-musculos; adb shell input keyevent BACK; sleep 1
 tap "Sugerirme uno"; shot 03-sugerido; tap "Otro"; tap "Mancuernas"; tap "Piernas"; tap "Fuerza"; shot 04-piernas; tap "Guardar"; ga guardada
 tap "Armar mi semana"; shot 05-semana; tap "4 días"; ga semana; shot 06-rutinas; baja; shot 07-rutinas
 tap "Torso"; shot 08-rutina; tap "Empezar"; sleep 2; shot 09-serie; tap "Más peso"; tap "^Peso: "; adb shell input text "43.5"; sleep 1; shot 10-escribir; for k in 1 2; do :; done; tap "Listo"; sleep 1; shot 11-peso; tap "Serie hecha"; shot 12-descanso; sg; tap "Menos repeticiones"; tap "Serie hecha"; sg; tap "^Serie 1: "; shot 13-corregir; tap "Más repeticiones"; tap "Listo"; shot 14-corregida; ga series
 tap "Serie hecha"; sleep 1; shot 15-siguiente; sg; tap "Cambiar ejercicio"; sleep 1; shot 16-cambiado; tap "Historial y cómo se hace"; shot 17-info; adb shell input keyevent BACK; sleep 1; tap "Serie hecha"; adb shell am force-stop $P; adb shell am start -n $P/.TrainActivity >/dev/null 2>&1; sleep 4; shot 18-sigue; tap "^Seguir con"; sleep 2; shot 18b-retoma; sg; tap "^Ejercicio 3"; shot 19-plancha; tap "Serie hecha"; sg; tap "Terminar"; shot 20-pregunta; tap "Terminar y guardar"; sleep 2; shot 21-cumplida; baja; shot 22-records; tap "Listo"; ga final
 fi
 adb shell input swipe 540 700 540 2100 300; sleep 1; shot 23-despues; tap "Historial"; shot 24-historial; tap "Torso"; shot 25-detalle; adb shell input keyevent BACK; sleep 1
 tap "Gimnasio"; baja; tap "Ejercicios"; tap "Bíceps"; shot 26-ejercicios; adb shell input keyevent BACK; sleep 1; tap "Nueva rutina"; tap "Agregar ejercicio"; tap "Buscar o escribir otro"; adb shell input text "remoraro"; sleep 2; shot 27-buscar; tap "^Agregar «"; sleep 1; shot 28-propio; tap "Agregar ejercicio"; sleep 1; sleep 1; tap "^Press de banca"; sleep 1; shot 28b-dos; tap "^Press de banca"; sleep 1; shot 29-editar; tap "Más repeticiones, desde"; tap "Subir"; sleep 1; tap "Nombre (ej. Piernas)"; adb shell input text "Propia"; adb shell input keyevent BACK; sleep 1; shot 30-rutina; tap "Guardar rutina"; ga propia
 tap "Salidas"; shot 31-salidas
elif [ "$MODO" = v21 ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 python3 - <<'Q'
import html,json,time
now=int(time.time()*1000); D=86400000
s=lambda n,*x:{"n":n,"s":[list(a) for a in x]}
g=[{"id":now-k*D-3600000,"n":"Torso","s":2700,"h":9,"v":900,"l":[s("Press de banca",(10,40),(9,40),(8,40)),s("Jalón al pecho",(12,35),(12,35),(12,35)),s("Plancha",(30,0),(35,0))],"ru":5} for k in (0,2,5,9,12)]
r=[{"id":5,"n":"Torso","e":[{"n":"Press de banca","s":3,"r":8,"kg":40,"d":90,"t":12},{"n":"Jalón al pecho","s":3,"r":8,"kg":37.5,"d":90,"t":12},{"n":"Plancha","s":2,"r":30,"kg":0,"d":60,"t":60}]}]
u=[{"id":now-k*D-7200000,"k":q,"s":t,"m":m,"g":0,"km":[]} for k,q,t,m in ((0,"CORRER",1800,5020),(3,"BICI",3000,15200),(8,"CAMINAR",2400,3100),(9,"CORRER",1500,4000))]
w=lambda k,o:html.escape(json.dumps(o))
open('e.xml','w').write('<map><string name="gimnasio">%s</string><string name="rutinas">%s</string><string name="salidas">%s</string></map>'%(w(0,g),w(0,r),w(0,u)))
G=[{"id":"v%d"%i,"at":now-d*D,"n":n,"r":p,"st":t} for i,(d,n,p,t) in enumerate([(40+k,"Pesas",30,"FUERZA") for k in range(50)]+[(18,"Estudiar",50,"CONCENTRACION"),(19,"Leer",50,"CONCENTRACION")]+[(35+k,"Mandado",50,"CALLE") for k in range(6)])]
open('f.xml','w').write('<map><string name="ganado">%s</string></map>'%w(0,sorted(G,key=lambda x:x["at"])))
Q
 for f in e:entrenar f:ficha; do adb push -q ${f%%:*}.xml /data/local/tmp/x.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/${f#*:}.xml' < /data/local/tmp/x.xml"; done
 adb shell am start -n $P/.TrainActivity >/dev/null 2>&1; sleep 5; shot 00-gim; baja; shot 01-gim2; adb shell input swipe 540 800 540 2000 200; sleep 1; tap "Ver el mes"; shot 02-mes; tap "Mes anterior"; shot 03-mes-antes; tap "Ver solo la semana"; tap "~gimnasio y correr"; shot 04-dia; adb shell input keyevent BACK; sleep 1
 tap "Torso"; shot 05-rutina; tap "Empezar"; sleep 2; shot 06-serie; adb shell settings put global animator_duration_scale 1; adb shell input keyevent BACK; sleep 1; tap "^Seguir con"; sleep 2; for k in 1 2 3; do shot 06-mueve-$k; done; tap "Menos repeticiones"; adb shell settings put global animator_duration_scale 0; for k in 1 2 3 4 5 6 7 8; do tap "^Peso: "; adb shell input text "4$k"; sleep 1.5; echo "[teclado $k] $(adb shell dumpsys window windows | grep -A3 'fitTypes=IME' | grep -o 'parent=[^ ]* \| frame=[^ ]*' | head -3 | tr '\n' ' ')"; [ $k = 3 ] && shot 06-teclado; tap "Listo"; sleep 0.5; done; shot 06-tras; shot 07-serie-b; adb shell input keyevent BACK; sleep 1
 tap "Salidas"; shot 08-salidas; adb shell input tap $(seek Kilómetros 0.24); sleep 1; shot 09-meta; tap "Bici"; shot 10-bici; tap "^Las kcal"; sleep 2; shot 11a-peso; adb shell dumpsys window windows | grep -E "Window #|mFrame|frame=|fitTypes|Insets" | head -60 > r/ventanas.txt 2>/dev/null || true; adb shell dumpsys window windows | grep -iE "Window #|frame=|fit" | head -50; adb shell input text "82"; sleep 1; shot 11b-peso; tap "Listo"; sleep 1; shot 11-peso; tap "Historial"; shot 12-historial; tap "^Correr"; sleep 6; shot 13-salida; adb shell input keyevent BACK; sleep 1
 tap "Gimnasio"; baja; baja; tap "Ejercicios"; for k in $(seq 10 22); do shot fig-$k; adb shell input swipe 540 1900 540 640 700; sleep 2; done; adb shell input keyevent BACK
 adb shell am start -n $P/.PlayerActivity >/dev/null 2>&1; sleep 4; shot 20-ficha; adb shell input swipe 540 1900 540 700 500; sleep 1; shot 21-niveles; adb shell input swipe 540 1900 540 700 500; sleep 1; shot 22-niveles; tap "^Concentración: nivel"; shot 23-detalle; adb shell input keyevent BACK
 adb shell am start -n $P/.MissionsActivity >/dev/null 2>&1; sleep 4; shot 24-misiones; tap "Nueva misión"; tap "^Prioridad"; shot 25-corazones; tap "^Urgente"; shot 26-urgente; adb shell input keyevent BACK; sleep 1; tap "Rutinas"; shot 27-rutinas
 adb shell am start -n $P/.ClockActivity >/dev/null 2>&1; sleep 4; shot 28-reloj; tap "Nueva alarma"; shot 29-alarma; adb shell input keyevent BACK; tap "Cronómetro"; shot 30-crono; tap "Temporizador"; shot 31-tempo
 abrir 8; tap "Ajustes"; shot 32-ajustes; baja; shot 33-ajustes2; adb shell input keyevent BACK
elif [ "$MODO" = cajon ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 gr(){ echo "[grupos $1] $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -E 'app_|drawer' | sed 's/&quot;/"/g' | tr -d '\n' | cut -c1-500)"; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15; shot 00-inicio; adb shell input swipe 965 1288 965 1288 1000; sleep 2; shot 00b-menu; adb shell input keyevent BACK; sleep 1
 tap "Todas las apps"; sleep 1; shot 01-grupos; adb shell input swipe 540 1900 540 700 500; sleep 1; shot 02-abajo; adb shell input swipe 540 1000 540 2000 300; sleep 1
 tap "Redes y chat"; shot 03-cerrado; gr cerrado; tap "Redes y chat, cerrado"; tap "Ordenar las apps"; shot 04-orden; tap "A a la Z"; adb shell input keyevent BACK; sleep 1; shot 05-letras; tap "Calendar"; sleep 3; adb shell input keyevent HOME; sleep 3; tap "Todas las apps"; tap "Ordenar las apps"; tap "Más usadas"; adb shell input keyevent BACK; sleep 1; shot 06-uso
 tap "Ordenar las apps"; tap "Por grupos"; adb shell input keyevent BACK; sleep 1; dd=$(tap "Calendar" | grep -o '[0-9]* [0-9]*$'); sleep 3; adb shell input keyevent HOME; sleep 3; tap "Todas las apps"; echo "calendar $dd"; adb shell input swipe $dd $dd 900; sleep 2; shot 07-menu; tap "Cambiar de grupo"; sleep 1; shot 08-grupo; tap "Crear un grupo"; adb shell input text "Mios"; tap "Crear"; sleep 1; shot 09-movida; gr movida
 tap "Buscar app"; adb shell input text "ca"; sleep 2; shot 10-busca
elif [ "${MODO#mundos}" != "$MODO" ]; then
 k=${MODO#mundos}; i=0
 for w in leonida_misiones leonida_noche vice_sunset vice_neon leonida los_santos old_west night_city pixel green_terminal san_andreas heat rivia vice_coast liberty ctos hyrule skyrim lands_between horizon assassin far_cry ghost bridges horizon_wilds spider hogwarts starfield kingdom saints just_cause mafia; do i=$((i+1)); [ $(((i-1)/8+1)) = $k ] || continue
  adb shell am force-stop $P; mundo $w; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 1; adb shell input keyevent HOME; sleep 13; shot $(printf %02d $i)-$w; done
elif [ "$MODO" = paleta ] || [ "$MODO" = paleta2 ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell am force-stop $P; [ "$MODO" = paleta ] && mundo green_terminal || mundo old_west
 python3 - <<'Q'
import html,json,time
now=int(time.time()*1000); D=86400000
s=lambda n,*x:{"n":n,"s":[list(a) for a in x]}
g=[{"id":now-k*D-3600000,"n":"Torso","s":2700,"h":9,"v":900,"l":[s("Press de banca",(10,40),(9,40)),s("Jalón al pecho",(12,35),(12,35))]} for k in (0,2,5)]
w=lambda k,o:html.escape(json.dumps(o))
open('e.xml','w').write('<map><string name="gimnasio">%s</string></map>'%w(0,g))
G=[{"id":"v%d"%i,"at":now-d*D,"n":n,"r":p,"st":t} for i,(d,n,p,t) in enumerate([(40+k,"Pesas",30,"FUERZA") for k in range(50)]+[(18,"Estudiar",50,"CONCENTRACION")]+[(35+k,"Mandado",50,"CALLE") for k in range(6)])]
open('f.xml','w').write('<map><string name="ganado">%s</string></map>'%w(0,sorted(G,key=lambda x:x["at"])))
Q
 for f in e:entrenar f:ficha; do adb push -q ${f%%:*}.xml /data/local/tmp/x.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/${f#*:}.xml' < /data/local/tmp/x.xml"; done
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 2; adb shell input keyevent HOME; sleep 14; shot 00-inicio
 tap "Todas las apps"; shot 01-cajon; adb shell input swipe 400 1500 400 1500 900; sleep 2; shot 02-menuapp; adb shell input keyevent BACK; adb shell input keyevent BACK; sleep 1
 ir(){ adb shell am start -n $P/.$1 >/dev/null 2>&1; sleep 4; }
 ir TrainActivity; shot 03-entrenar; tap "Gimnasio"; shot 04-gimnasio; baja; shot 04b-gimnasio; tap "Salidas"; shot 05-salidas
 ir MissionsActivity; shot 06-misiones; tap "Nueva misión"; shot 07-nueva; adb shell input keyevent BACK; adb shell input keyevent BACK; sleep 1
 ir PlayerActivity; shot 08-ficha; baja; shot 09-ficha; ir ClockActivity; shot 10-reloj; tap "Nueva alarma"; shot 11-alarma; adb shell input keyevent BACK; adb shell input keyevent BACK; sleep 1
 ir SettingsActivity; sleep 4; shot 12-mapa; tap "Ajustes"; shot 13-ajustes; adb shell input keyevent BACK; sleep 1
 echo "antes: $(adb shell pidof $P)"; ir TrainActivity; ir SettingsActivity; tap "Elegir estilo"; shot 14-estilos; tap "GTA 6: Neón"; sleep 3; shot 15-neon; tap "Cambiar según la hora"; shot 16-hora; adb shell input keyevent BACK; sleep 1; shot 17-mapaneon
 ir TrainActivity; shot 18-entrenarneon; adb shell input keyevent HOME; sleep 6; shot 19-inicioneon; tap "Todas las apps"; shot 20-cajonneon; adb shell input keyevent BACK; sleep 1
 menu(){ adb shell input swipe 540 1150 540 1150 900; sleep 2; }; menu; shot 21-menu; tap "Íconos de las apps"; tap "Colores"; shot 22-colores; adb shell input keyevent BACK; sleep 1
 # Con el cajón abierto, el cambio llega igual.
 tap "Todas las apps"; adb shell am start -n $P/.SettingsActivity >/dev/null 2>&1; sleep 4; tap "Elegir estilo"; baja; shot 22b-nombres; tap "Fallout"; baja; shot 22c-nombres; baja; shot 22d-nombres; adb shell input keyevent HOME; sleep 6; shot 23-vuelta; tap "Todas las apps"; shot 24-cajon
elif [ "${MODO#tienda}" != "$MODO" ]; then
 LA=-34.5885; LO=-58.4300; [ "$MODO" = tienda2 ] && { LA=-34.6200; LO=-58.3715; }; [ "$MODO" = tienda3 ] && { LA=-34.5880; LO=-58.3935; }
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell am force-stop $P; mundo green_terminal 17 $LA $LO; abrir 14; shot 00-mapa; n=0
 titulo(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml u.xml >/dev/null; python3 -c "
import re;print('  | '.join(t for t in re.findall(r'text=\"([^\"]+)\"',open('u.xml').read())))"; }
 for y in 700 900 1100 1300 1500; do for x in 200 420 640 860; do adb shell input tap $x $y; sleep 1; adb shell dumpsys window | grep -m1 mCurrentFocus | grep -q "SettingsActivity" ; sleep 3; t=$(titulo); case "$t" in *OpenStreetMap,*) n=$((n+1)); echo "[$x $y] $t"; case "$t" in *errado,*|*bierto*|*llamar*) shot $((10+n))-tienda;; esac; adb shell input keyevent BACK; sleep 1;; esac; done; done
 adb shell "run-as $P cat shared_prefs/negocios.xml" | sed 's/&quot;/"/g' | cut -c1-900
 adb shell cmd connectivity airplane-mode enable; sleep 2; adb shell "run-as $P rm shared_prefs/negocios.xml"; adb shell am force-stop $P; abrir 10
 for y in 700 900 1100 1300; do for x in 200 420 640 860; do adb shell input tap $x $y; sleep 3; t=$(titulo); case "$t" in *OpenStreetMap,*) echo "[sin red] $t"; shot 30-sinred; adb shell cmd connectivity airplane-mode disable; sleep 8; tap "~No se pudieron buscar más datos"; sleep 5; shot 31-reintento; echo "[con red] $(titulo)"; tap "Nueva misión acá"; shot 32-mision; tap "Guardar"; sleep 2; shot 33-guardada; break 2;; esac; done; done
 adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -o 'missions_json.*' | cut -c1-300
elif [ "$MODO" = negocios ]; then
 for r in NORMAL TODO CERCA; do for z in 14.3 15.5; do adb shell am force-stop $P; python3 - $r $z <<'Q'
import sys,re
s=open('p.xml').read(); s=re.sub(r'<float name="zoom"[^>]*/>|<(long) name="last_l(at|on)"[^>]*/>','',s)
import struct
f=lambda v: struct.unpack('>q',struct.pack('>d',v))[0]
s=s.replace('<map>','<map><string name="shop_reach">%s</string><float name="zoom" value="%s" /><boolean name="tilt3d" value="true" /><long name="last_lat" value="%d" /><long name="last_lon" value="%d" />'%(sys.argv[1],sys.argv[2],f(-34.6045),f(-58.3815)),1)
open('n.xml','w').write(s)
Q
 adb emu geo fix -58.3815 -34.6045 >/dev/null; seed n.xml; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 2; adb shell input keyevent HOME; sleep 16; shot $r-$z-a
 c0=$(adb shell "cat /proc/\$(pidof $P)/stat" | awk '{print $14+$15}'); for k in 1 2 3 4; do adb shell input swipe 300 1500 300 800 500; adb shell input swipe 300 800 700 1200 500; done; sleep 4; c1=$(adb shell "cat /proc/\$(pidof $P)/stat" | awk '{print $14+$15}'); echo "[$r $z] cpu de mover: $((c1-c0)) centesimas"; shot $r-$z-b; done; done
 adb logcat -d | grep -iE "MapaVivo|Mbgl" | grep -iE "filter|expres|error" | head -5
elif [ "$MODO" = apps ]; then
 adb shell am force-stop $P; sed 's#<map>#<map><string name="missions_json">[{\&quot;id\&quot;:1,\&quot;t\&quot;:\&quot;Comprar cafe\&quot;,\&quot;p\&quot;:2,\&quot;done\&quot;:false}]</string>#' p.xml > m.xml; seed m.xml; adb shell pm enable --user 0 $H; for k in 1 2 3 4; do sleep 2; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 2; adb shell dumpsys role | grep -A4 role.HOME | grep -q mapavivo && break; done; quien puesto; adb shell input keyevent HOME; sleep 14; shot 00-inicio
 adb shell input swipe 540 1000 540 1000 900; sleep 2; shot 01-menu; tap "Orden y tamaño de las apps"; sleep 1; shot 02-panel
 for l in Izquierda Barra Grilla Rueda; do tap "$l"; sleep 1; shot 03-$l-panel; adb shell input keyevent BACK; sleep 2; shot 03-$l; adb shell input swipe 540 1000 540 1000 900; sleep 2; tap "Orden y tamaño de las apps"; done
 adb shell input tap $(seek "Tamaño" 0.95); sleep 1; shot 04-rueda-grande; tap "Derecha"; sleep 1; adb shell input tap $(seek "Tamaño" 0.02); sleep 1; adb shell input keyevent BACK; sleep 1; shot 05-derecha-chica
 tap "Ajustar la cámara"; sleep 1; shot 06-camara; adb shell input tap $(seek "Giro" 0.7); sleep 2; adb shell input tap $(seek "Inclinación" 0.9); sleep 2; adb shell input tap $(seek "Zoom" 0.55); sleep 4; shot 07-girada; adb shell input keyevent BACK; sleep 2; shot 08-girada; datos
 adb shell input keyevent HOME; sleep 2; abrir 8; shot 09-app; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -E "bearing|apps_"
 inicio; adb shell cmd role add-role-holder android.app.role.HOME com.google.android.apps.nexuslauncher; sleep 2; quien otro; adb shell input keyevent HOME; sleep 12; shot 10-fondo; adb emu geo fix -58.3645 -34.6079 >/dev/null; sleep 12; shot 11-fondo-norte
elif [ "$MODO" = perfil ]; then
 adb push -q cara.jpg /sdcard/Download/cara.jpg; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/cara.jpg >/dev/null
 pf(){ adb shell am start -n $P/.PlayerActivity >/dev/null 2>&1; sleep 4; }
 adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1; pf; shot 00-vacia; tap "Editar mis datos"; sleep 1; shot 01-datos
 for cc in "Nombre o apodo=Lucia" "Profesión o carrera=Ingenieria%sen%ssistemas" "Barrio o ciudad=Leonida"; do tap "${cc%%=*}"; adb shell input text "${cc#*=}"; sleep 1; [ "${cc:0:1}" = B ] && shot 01-teclado; adb shell input keyevent BACK; sleep 1; done
 for g in "Música" "Videojuegos" "Café" "Cine y series"; do tap "$g"; done; shot 02-llena; adb shell input swipe 540 1800 540 800 300; sleep 1; tap "Guardar"; sleep 1; shot 03-guardada
 sleep 25; adb shell content query --uri content://media/external/images/media --projection _display_name; tap "Poner mi foto"; sleep 6; shot 04-elegir; if [ "$(adb shell getprop ro.build.version.sdk | tr -d "\r")" = 36 ]; then adb shell input tap 180 1400; else adb shell input tap 200 1090; fi; sleep 5; shot 05-encuadre; adb shell input swipe 540 900 540 1100 300; tap "Guardar"; sleep 2; shot 06-con-foto
 adb shell input swipe 540 1900 540 700 400; sleep 1; shot 07-abajo; adb shell run-as $P ls -la files | grep ficha; adb shell "run-as $P cat shared_prefs/ficha.xml" | grep -o 'perfil.*' | cut -c1-300
 adb shell am force-stop $P; abrir 6; tap "Ajustes"; tap "Avanzada"; tap "Copia de seguridad"; sleep 1; shot 08-copia; tap "Guardar una copia"; sleep 3; tap "SAVE"; tap "Save"; sleep 2; adb shell ls -la /sdcard/Download /sdcard/Documents | grep copia
elif [ "$MODO" = estrellas ]; then
 mis(){ adb shell am force-stop $P; python3 - "$@" <<'Q'
import sys,json,html,datetime as d,re
T=d.date.today(); ms=[]
for i,a in enumerate(sys.argv[1:]):
    p,n=a.split(':'); m={"id":100+i,"t":"Tarea %d"%i,"p":int(p),"done":False}
    if n!='x': m["due"]=str(T-d.timedelta(days=int(n)))
    ms.append(m)
s=open('p.xml').read(); s=s.replace('<map>','<map><string name="missions_json">%s</string>'%html.escape(json.dumps(ms)),1)
open('m.xml','w').write(s)
Q
 seed m.xml; }
 fich(){ adb shell am force-stop $P; adb shell input keyevent HOME; sleep 12; shot $1-inicio; tap "Todas las apps"; tap "Perfil"; sleep 2; shot $1-ficha; }
 grep -o 'KEY_MISSIONS = "[a-z_]*"' app/src/main/java/com/pronectis/mapavivo/Prefs.kt 2>/dev/null
 for m in 20 5; do adb shell am force-stop $P; python3 -c "
import time,json,html
s={'r':{'id':5,'n':'Piernas','e':[{'n':'Sentadillas','s':1,'r':10,'kg':20,'d':0}]},'i':int(time.time()*1000)-$m*60000,'e':0,'s':0,'h':5,'v':900.0,'d':0}
open('e.xml','w').write('<map><string name=\"rutina_en_curso\">%s</string></map>'%html.escape(json.dumps(s)))"
 adb push -q e.xml /data/local/tmp/e.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/entrenar.xml' < /data/local/tmp/e.xml"; abrir 8; tap "Ajustes"; tap "Entrenar"; tap "Seguir con Piernas"; sleep 1; tap "Serie hecha"; sleep 1; shot 0-gim$m; tap "Listo"; done
 W=$(python3 -c "
import datetime as d,time,json,html
n=int(time.time()*1000);D=86400000
print(html.escape(json.dumps([{'id':'g%d'%k,'at':n-(50+k)*D,'n':'Pesas','r':30,'st':'FUERZA','u':0.015} for k in range(40)])))")
 RS=$(python3 -c "
import datetime as d,json,html
T=d.date.today(); print(html.escape(json.dumps([{'de':str(T-d.timedelta(days=49)),'a':str(T-d.timedelta(days=22))}])))")
 fi2(){ echo "<map><string name=\"ganado\">$W</string>$1</map>" > f.xml; adb push -q f.xml /data/local/tmp/f.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/ficha.xml' < /data/local/tmp/f.xml"; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3
 echo "esperado: a=0 b=1 (1 corazon 9 dias) c=3 (3 corazones 3 dias) d=5 e=1"
 mis 1:0 2:-2 3:x; fi2 ""; fich a; mis 1:9 2:x; fich b; mis 3:3 1:-1; fi2 "<string name=\"refugio\">$RS</string>"; fich c; mis 3:5 3:4 2:9 1:2 1:0; fich d
 tap "~atrasadas. Cumplilas o pasalas a otro día."; sleep 2; shot d-misiones; adb shell input keyevent HOME; sleep 2; tap "Todas las apps"; tap "Perfil"; sleep 1; for k in 1 2 3 4; do adb shell input swipe 500 1900 500 400 250; sleep 1; done; shot e0-abajo; tap "Refugio"; sleep 1; shot e1-panel; tap "Entrar al Refugio"; sleep 1; adb shell input swipe 500 500 500 2000 200; sleep 1; shot e2-refugio; adb shell "run-as $P cat shared_prefs/ficha.xml" | grep -o 'refugio.*' | cut -c1-200
 adb shell input keyevent HOME; sleep 3; shot e3-inicio; tap "Todas las apps"; tap "Perfil"; sleep 1; tap "Estás en el Refugio"; sleep 1; shot e4-sale; adb shell "run-as $P cat shared_prefs/ficha.xml" | grep -o 'refugio.*' | cut -c1-200
elif [ "$MODO" = alarma ] || [ "$MODO" = tiempo ] || [ "$MODO" = reinicio ]; then
 C=$P/.ClockActivity; cj(){ echo "[$1] $(adb shell "run-as $P cat /data/user_de/0/$P/shared_prefs/reloj.xml" | sed 's/&quot;/"/g' | cut -c1-700)"; }
 son(){ echo "[suena $1] $(adb shell dumpsys activity services $P | grep -E 'RingService|isForeground' | tr -s ' ' | tr '\n' ' ' | cut -c1-260) | $(adb shell dumpsys audio | grep -iE 'USAGE_ALARM' | grep -iE 'state:started' | head -1 | cut -c1-200)"; }
 prox(){ echo "[próxima $1] $(adb shell dumpsys alarm | grep -iE 'next alarm clock|nextAlarmClock|Alarm clock:' -A3 | head -6 | tr '\n' ' ' | cut -c1-400)"; }
 falta(){ while [ $(( 60 - $(date +%s) % 60 )) -lt $1 ]; do sleep 1; done; }
 semilla(){ T=$(( $(date +%s) + $1 )); HH=$(adb shell date -d @$T +%H | tr -d '\r'); MM=$(adb shell date -d @$T +%M | tr -d '\r'); adb shell am force-stop $P
  echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><int name=\"ultimo_id\" value=\"1\" /><string name=\"alarmas\">[{&quot;id&quot;:1,&quot;h&quot;:$((10#$HH)),&quot;m&quot;:$((10#$MM)),&quot;dias&quot;:127,&quot;nombre&quot;:&quot;Ir a trabajar&quot;,&quot;on&quot;:true,&quot;vibra&quot;:true,&quot;tono&quot;:&quot;$2&quot;,&quot;pos&quot;:1,&quot;dia&quot;:0,&quot;hasta&quot;:0,&quot;sono&quot;:$(date +%s)000}]</string></map>" > r.xml
  adb push -q r.xml /data/local/tmp/r.xml; adb shell "run-as $P sh -c 'mkdir -p /data/user_de/0/$P/shared_prefs; cat > /data/user_de/0/$P/shared_prefs/reloj.xml' < /data/local/tmp/r.xml"; adb shell rm -f /sdcard/u.xml; }
 adb shell pm grant $P android.permission.POST_NOTIFICATIONS; abrir 8
 if [ "$MODO" = alarma ]; then
  adb shell am start -n $C; sleep 4; shot 00-vacia; tap "Nueva alarma"; sleep 1; shot 01-nueva; tap "lun"; tap "mié"; tap "Mapa Vivo"; tap "15 min"; shot 02-elegida; tap "Guardar"; sleep 1; shot 03-lista; cj guardada; prox guardada
  tap "Nueva alarma"; tap "Elegir otro"; sleep 3; shot 04-tonos; frente tonos; adb shell input keyevent BACK; sleep 1; tap "Guardar"; sleep 1; shot 05-dos
  falta 30; semilla 60 ""; adb shell am start -n $C; sleep 3; shot 06-antes; prox sembrada; adb shell input keyevent HOME; sleep 1; adb shell input keyevent POWER; sleep 62; shot 07-suena; son bloqueada; frente bloqueada; tap "Posponer 1 min"; sleep 2; cj pospuesta; son pospuesta; prox pospuesta; shot 08-pospuesta
  adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 1; adb shell am start -n $C; sleep 2; shot 09-lista-pospuesta; adb shell input keyevent HOME; sleep 56; shot 10-encima; son otra; adb shell cmd statusbar expand-notifications; sleep 2; shot 11-avisos; tap "Apagar"; tap "APAGAR"; sleep 2; son apagada; cj final; prox final
 elif [ "$MODO" = tiempo ]; then
  adb shell am start -n $C; sleep 4; tap "Cronómetro"; shot 00-crono; tap "Empezar"; sleep 2; adb shell input tap 290 1100; sleep 3; adb shell input tap 290 1100; sleep 1; adb shell input tap 290 1100; sleep 1; shot 01-corre; cj corre; adb shell input keyevent HOME; sleep 2; adb shell cmd statusbar expand-notifications; sleep 2; shot 02-aviso-crono; adb shell cmd statusbar collapse; sleep 1
  adb shell am start -n $C; sleep 2; adb shell input tap 780 1100; sleep 1; shot 03-pausa; tap "Temporizador"; sleep 1; shot 04-temporizador; tap "1 min"; tap "Empezar"; sleep 1; shot 05-cuenta; adb shell input keyevent HOME; sleep 2; adb shell cmd statusbar expand-notifications; sleep 2; shot 06-aviso; adb shell cmd statusbar collapse; adb shell input keyevent POWER
  adb shell am kill $P; sleep 58; shot 07-termina; son termina; tap "1 minuto más"; sleep 2; son mas; cj mas; sleep 60; shot 08-otra; tap "Listo"; sleep 2; son listo; cj listo
 else
  falta 20; semilla 240 ""; adb shell am start -n $C; sleep 3; prox antes; adb shell locksettings set-pin 1234; sleep 1; adb reboot; adb wait-for-device; adb root; adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 2; done; sleep 15; echo "usuario: $(adb shell am get-started-user-state 0)"; prox reiniciado
  L=$(( T - T % 60 + 8 - $(date +%s) )); echo "faltan $L"; [ $L -gt 0 ] && sleep $L; shot 00-suena; son reiniciado; echo "usuario: $(adb shell am get-started-user-state 0)"; adb shell input tap 540 2190; sleep 3; son apagada; shot 01-apagada
 fi
elif [ "$MODO" = todos ]; then
 ic(){ echo "[$1] $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep icon | tr -d '\n' | sed 's/&quot;//g' | cut -c1-520)"; }
 ap(){ local n; for n in 1 2 3; do adb shell input swipe 965 1480 965 1480 1200; sleep 3; adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -q "Cambiar" && break; frente "sin menú $n"; shot 03-sin-menu-$n; done; echo "menú al intento $n"; }
 abrir 10; tap "Ajustes"; shot 00-ajustes; tap "Íconos de las apps"; sleep 3; shot 01-panel; tap "Color del ícono 1"; tap "Color del fondo azul noche"; sleep 1; shot 02-elegido; ic ajustes
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15; shot 03-inicio
 ap; tap "Cambiar ícono"; shot 04-app; tap "Solo esta"; tap "Color del ícono blanco"; tap "Color del fondo 1"; sleep 1; shot 05-solo; ic solo; tap "Auto y taxi"; tap "Todas las apps"; shot 06-todas; tap "Color del ícono 2"; sleep 1; shot 07-todas; ic todas; adb shell input keyevent BACK; sleep 1; shot 08-inicio
 abrir 5; tap "Ajustes"; tap "Íconos de las apps"; sleep 2; tap "Originales"; sleep 1; shot 09-originales; tap "Color del ícono 2"; sleep 1; shot 10-vuelve; ic fin
elif [ "$MODO" = relojes ]; then
 R="Color del reloj (paleta LEONIDA: NOCHE)"; cl(){ adb shell input swipe 540 250 540 250 900; sleep 2; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15
 adb shell input swipe 960 2225 960 2225 900; sleep 3; shot 00-cajon; tap "Color del fondo azul noche"; tap "Color del ícono 1"; sleep 1; shot 01-cajon; adb shell input keyevent BACK; sleep 1; shot 02-inicio
 cl; shot 03-reloj; tap "$R 1"; sleep 1; shot 04-rosa; tap "$R negro"; sleep 1; shot 05-negro; tap "Gigante"; tap "$R 2"; sleep 1; adb shell input keyevent BACK; sleep 1; shot 06-gigante; adb shell input keyevent HOME
 abrir 6; tap "Elegir estilo"; tap "LEONIDA: DÍA"; sleep 2; adb shell input keyevent BACK; sleep 1; adb shell input keyevent HOME; sleep 10; shot 07-dia; adb shell input swipe 200 300 200 300 900; sleep 2; tap "Semana"; tap "Color del reloj (paleta LEONIDA: DÍA) azul noche"; sleep 1; adb shell input keyevent BACK; sleep 1; shot 08-dia-azul
 abrir 5; tap "Elegir estilo"; tap "LEONIDA: NOCHE"; sleep 1; adb shell input keyevent BACK; tap "Ajustes"; tap "Reloj del inicio"; sleep 1; tap "Mostrar el reloj"; sleep 1; shot 08-reloj-fondo; adb shell input keyevent BACK; adb shell input keyevent BACK; fijar 09 "Home screen and lock screen"; adb shell input keyevent HOME; sleep 8; shot 10-noche
 adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -E "icon|clock_" | cut -c1-300
elif [ "$MODO" = tinta ]; then
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15; shot 00-inicio
 ap(){ adb shell input swipe 975 1450 975 1450 1200; sleep 2; }
 menu(){ adb shell input swipe 540 1150 540 1150 900; sleep 2; }
 ap; shot 01-app; tap "Subir"; shot 02-subida; tap "Bajar"; tap "Cambiar ícono"; shot 03-elegir; tap "Color del ícono 1"; shot 04-tinta; tap "Color del fondo azul noche"; shot 05-fondo; tap "Su silueta"; shot 06-silueta; adb shell input keyevent BACK; sleep 1; shot 07-queda
 menu; shot 08-mapa; tap "Íconos de las apps"; tap "Color del ícono 1"; shot 09-todos; tap "Color del fondo azul noche"; shot 10-todos-azul; tap "Color del ícono azul noche"; shot 11-iguales; tap "Color del ícono 2"; adb shell input keyevent BACK; sleep 1; shot 12-final
 adb shell am force-stop $P; adb shell input keyevent HOME; sleep 10; shot 13-reinicio; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep icon
 tap "Todas las apps"; adb shell input swipe 400 900 400 900 900; sleep 2; shot 14-lista; adb shell input keyevent BACK; adb shell input keyevent BACK; menu; tap "Íconos de las apps"; tap "Colores"; shot 15-colores; tap "Originales"; shot 16-originales
elif [ "$MODO" = ciclo ]; then
 hora(){ adb shell cmd alarm set-timezone $(python3 -c "
import time
o=($1-time.gmtime().tm_hour+24)%24
o=o-24 if o>12 else o
print('Etc/GMT%+d'%-o if o else 'Etc/GMT')") >/dev/null; sleep 1; }
 paleta(){ echo "[paleta $1] $(adb shell date +%H:%M) $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -E 'name="(world|day_cycle)' | tr -d '\n' | cut -c1-460)"; }
 python3 - <<'Q'
import html,re
t=open('p.xml').read(); t=t.replace('<map>','<map><string name="icon_ink">BELLEZA</string><string name="app_icons">'+html.escape('{"com.android.chrome/com.google.android.apps.chrome.Main":{"color":"BELLEZA","tinta":"BLANCO","original":false,"silueta":false}}')+'</string>',1); open('q.xml','w').write(t)
Q
 adb shell am force-stop $P; seed q.xml; hora 12; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15; shot 00-noche-rosa; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep icon
 abrir 6; tap "Ajustes"; tap "Paletas según la hora"; shot 01-panel; tap "Cambiar la paleta sola"; sleep 5; shot 02-prendido; paleta dia; adb shell input keyevent BACK; sleep 1; adb shell input keyevent HOME; sleep 10; shot 03-inicio-dia
 hora 19; sleep 12; shot 05-atardecer; paleta atardecer
 adb shell input swipe 540 1150 540 1150 900; sleep 2; tap "Íconos de las apps"; tap "Color del ícono 2"; sleep 1; shot 06-iconos; adb shell input keyevent BACK; sleep 1
 hora 22; sleep 12; shot 07-noche; paleta noche; hora 7; sleep 12; shot 08-manana; paleta manana; hora 3; sleep 10; paleta madrugada
 abrir 8; shot 08b-app; tap "Elegir estilo"; shot 09-estilos; tap "GTA 6: Neón"; sleep 3; shot 10-mano; paleta mano; adb shell input keyevent BACK; tap "Ajustes"; tap "Paletas según la hora"; tap "Hora de Noche"; shot 11-hora; adb shell input keyevent BACK; tap "Paleta de Día"; shot 12-elegir; tap "LEONIDA: PLAYA"; shot 13-elegida; paleta elegida
elif [ "$MODO" = gimnasio ]; then
 abrir 8; tap "Ajustes"; shot 00-ajustes; tap "Entrenar"; sleep 1; tap "Usar un ejemplo"; tap "Cuerpo completo"; tap "Empezar"; sleep 2; tap "Más peso"; tap "Más peso"; tap "Serie hecha"; sleep 1; shot 01-descanso; adb shell input tap 808 1496; adb shell input tap 808 1496; sleep 1; shot 01b-mas; adb shell input tap 287 1496; sleep 2; shot 01c-sigue; tap "Serie hecha"; adb shell input tap 287 1496; sleep 2; tap "Serie hecha"; sleep 1; shot 02-cambia; adb shell input tap 287 1496; sleep 2; shot 02b-flexiones
 adb shell am force-stop $P; abrir 6; tap "Ajustes"; tap "Entrenar"; sleep 1; shot 03-retomar; tap "Seguir con Cuerpo completo"; sleep 1; tap "Pasar al siguiente"; shot 04-salto; tap "Terminar"; shot 05-pregunta; tap "Terminar y guardar"; sleep 1; shot 06-cumplida; tap "Listo"; sleep 1
 tap "Nueva rutina"; tap "Nombre (ej. Piernas)"; adb shell input text Piernas; adb shell input keyevent BACK; sleep 1; shot 07-nueva; tap "Agregar ejercicio"; tap "Nombre (ej. Sentadillas)"; adb shell input text Estocadas; adb shell input keyevent BACK; sleep 1; tap "Más series"; tap "Más descanso"; shot 08-ejercicio; tap "Listo"; shot 09-armada; tap "Guardar rutina"; sleep 1; shot 10-rutinas; baja; shot 11-historial
 adb shell "run-as $P cat shared_prefs/entrenar.xml" | cut -c1-900
elif [ "$MODO" = guardia ]; then
 adb shell "run-as $P sh -c 'mkdir -p shared_prefs; echo \"<map><int name=\\\"intentos\\\" value=\\\"2\\\" /></map>\" > shared_prefs/inicio.xml; cat shared_prefs/inicio.xml'"
 abrir 6; tap "Ajustes"; tap "Dock"; tap "Pantalla de inicio"; tap "Verlo sin cambiar nada"; sleep 5; shot 00-seguro; tap "Probar con el mapa"; sleep 12; shot 01-mapa; frente mapa; quien guardia
elif [ "$MODO" = copia ]; then
 ent(){ adb shell "run-as $P sh -c 'cat shared_prefs/entrenar.xml; cat files/salidas/*'" | tr -d '\n' | cut -c1-500; echo; }
 python3 - <<'Q'
import html
t='<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="salidas">%s</string><string name="rutinas">%s</string></map>'%(html.escape('[{"id":1798700000000,"k":"CORRER","s":1800,"m":5020,"g":5000,"km":[350,360]}]'),html.escape('[{"id":5,"n":"Piernas","e":[{"n":"Sentadillas","s":4,"r":8,"kg":42.5,"d":90}]}]'))
open('e.xml','w').write(t)
Q
 adb push -q e.xml /data/local/tmp/e.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/entrenar.xml; mkdir -p files/salidas; echo -n \"_p~iF~ps|U_ulLnnqC\" > files/salidas/1798700000000.txt' < /data/local/tmp/e.xml"; echo "[ent antes]"; ent
 RJ=/data/user_de/0/$P/shared_prefs/reloj.xml; rj(){ echo "[reloj $1] $(adb shell "run-as $P cat $RJ" | sed 's/&quot;/"/g' | grep alarmas | cut -c1-500)"; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -E '_ink|_back|day_cycle|icon_pack|notes_json|contacts_json|clock_side|tools_|weather|apps_layout|niebla|sonidos'; }
 echo '<map><int name="ultimo_id" value="2" /><string name="alarmas">[{&quot;id&quot;:1,&quot;h&quot;:7,&quot;m&quot;:30,&quot;dias&quot;:31,&quot;nombre&quot;:&quot;Trabajo&quot;,&quot;on&quot;:true,&quot;vibra&quot;:true,&quot;tono&quot;:&quot;mapa-vivo&quot;,&quot;pos&quot;:15,&quot;dia&quot;:0,&quot;hasta&quot;:0,&quot;sono&quot;:5},{&quot;id&quot;:2,&quot;h&quot;:9,&quot;m&quot;:0,&quot;dias&quot;:0,&quot;nombre&quot;:&quot;&quot;,&quot;on&quot;:false,&quot;vibra&quot;:false,&quot;tono&quot;:&quot;&quot;,&quot;pos&quot;:10,&quot;dia&quot;:20000,&quot;hasta&quot;:0,&quot;sono&quot;:5}]</string></map>' > r.xml
 adb push -q r.xml /data/local/tmp/r.xml; adb shell "run-as $P sh -c 'mkdir -p /data/user_de/0/$P/shared_prefs; cat > $RJ' < /data/local/tmp/r.xml"; sed 's#<map>#<map><string name="clock_side">DERECHA</string><string name="apps_layout">CENTRO</string><boolean name="tools_top" value="true" /><boolean name="tools_fold" value="true" /><float name="tools_size" value="0.7" /><boolean name="weather_clock" value="false" /><float name="weather_force" value="0.9" /><boolean name="niebla" value="true" /><boolean name="sonidos" value="false" /><string name="clock_ink_leonida_noche">CAFES</string><string name="clock_ink_back_leonida_noche">NINGUNO</string><string name="clock_ink_min_leonida_noche">#12AB34</string><string name="icon_ink_leonida_noche">BELLEZA</string><string name="icon_back_leonida_noche">AZUL</string><string name="icon_pack_leonida_noche">SKYRIM</string><string name="contacts_json">[{\&quot;id\&quot;:9,\&quot;n\&quot;:\&quot;Juan\&quot;,\&quot;t\&quot;:\&quot;1155550199\&quot;,\&quot;g\&quot;:\&quot;AMIGO\&quot;}]</string><string name="notes_json">[{\&quot;id\&quot;:7,\&quot;t\&quot;:\&quot;Compras\&quot;,\&quot;x\&quot;:\&quot;\&quot;,\&quot;fija\&quot;:true,\&quot;v\&quot;:5,\&quot;i\&quot;:[{\&quot;t\&quot;:\&quot;pan\&quot;,\&quot;ok\&quot;:true}]}]</string>#' p.xml > c.xml; seed c.xml; rj antes
 abrir 12; tap "Ajustes"; tap "Avanzada"; tap "Copia de seguridad"; shot 02-copia; tap "Guardar una copia"; sleep 4; tap "SAVE"; tap "Save"; sleep 3; echo "[antes]"; datos
 adb shell am force-stop $P; sed 's/<string name="places_json">.*<.string>//; s/leonida_noche/vice_neon/' p.xml > q.xml; seed q.xml; adb shell "run-as $P rm -rf files/salidas shared_prefs/entrenar.xml $RJ"; echo "[borrado]"; datos; rj borrado
 abrir 8; tap "Ajustes"; tap "Avanzada"; tap "Copia de seguridad"; tap "Recuperar una copia"; sleep 4; shot 05-elegir; adb shell input tap 294 900; sleep 3; shot 06-confirma; tap "RECUPERAR"; tap "Recuperar"; sleep 5; shot 07-recuperada; echo "[despues]"; datos; echo "[ent despues]"; ent; rj despues
elif [ "$MODO" = reloj ]; then
 abrir 12; tap "Ajustes"; baja; shot 00-ajustes; tap "Reloj del inicio"; tap "Mostrar el reloj"; tap "Gigante"; sleep 1; shot 01-reloj; adb shell input keyevent BACK; sleep 1; inicio; sleep 8; shot 09-inicio; adb shell locksettings set-pin 1111
 adb shell input keyevent POWER; sleep 2; adb shell input keyevent POWER; sleep 3; shot 10-bloqueo; adb shell wm dismiss-keyguard; sleep 2; adb shell input text 1111; adb shell input keyevent 66; sleep 4; shot 11-desbloqueo; datos
 adb shell input tap 540 200; sleep 5; frente alarmas; shot 13-alarmas; adb logcat -d | grep -E "SET_ALARM|SHOW_ALARMS|MapaVivo:" | tail -4
elif [ "$MODO" = mejoras ]; then
 abrir 14; shot 00-colores; tap "Inclinar el mapa"; sleep 2; shot 01-inclina; tap "Inclinación del 3D"; sleep 1; shot 02-medio; adb shell input swipe 600 1730 850 1730 500; sleep 1; shot 03-mas; datos
 tap "Ajustes"; tap "Mapa"; tap "Negocios en el mapa"; sleep 1; shot 04-panel; tap "Paradas de colectivo en el fondo"; adb shell input keyevent BACK; sleep 1; inicio; sleep 15; shot 05-inicio; datos
elif [ "$MODO" = toque ]; then
 abrir 14; shot 00-app; adb shell input tap 320 1060; sleep 3; shot 01-app-ficha; tap "Ver en Google Maps"; sleep 6; frente app; shot 02-app-maps
 abrir 3; tap "Elegir estilo"; shot 03-estilos; adb shell input keyevent BACK; sleep 1; tap "Usar como fondo"; sleep 6; tap "Set wallpaper"; tap "Home screen"; adb shell input keyevent HOME; sleep 20; shot 04-inicio
 adb shell input tap 320 1060; sleep 2; shot 05-toque; adb shell input tap 540 712; sleep 8; frente fondo; tap "~kip"; sleep 6; shot 06-maps
 adb shell input keyevent HOME; sleep 4; adb shell input tap 256 1342; sleep 2; shot 07-otro; adb shell input tap 560 1300; sleep 2; shot 08-cierra
 abrir 4; tap "Inclinar el mapa"; adb shell input keyevent HOME; sleep 14; shot 09-incl; adb shell input tap 256 1240; sleep 2; shot 10-incl-toque
 adb logcat -d | grep -E "Background activity|BAL_BLOCK|apps.maps.*START|START.*apps.maps|MapaVivo:" | tail -15; adb shell pm list packages | grep apps.maps; adb shell "run-as $P cat shared_prefs/registro_fondo.xml"
elif [ "$MODO" = arranque ] || [ "$MODO" = arranque2 ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell pm clear $P; for p in ACCESS_BACKGROUND_LOCATION ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do adb shell pm revoke $P android.permission.$p; done; sleep 2; quien antes
 adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/.SettingsActivity >/dev/null; sleep 7; shot 00-primera; frente primera
 if [ "$MODO" = arranque ]; then
  tap "Permitir ubicación"; shot 01-permiso; tap "While using the app"; sleep 3; shot 02-inicio; tap "Usarlo como mi inicio"; sleep 3; shot 03-cartel; tap "Mapa Vivo"; tap "Set as default"; sleep 6; quien elegido; frente elegido; shot 04-estilo
  tap "GTA 6: Noche"; shot 05-noche; tap "Me quedo con este"; shot 06-fondo; tap "Usar como fondo"; sleep 6; shot 07-vista; tap "Set wallpaper"; tap "Home screen and lock screen"; sleep 6; frente fondo; shot 08-siempre; tap "Permitir todo el tiempo"; sleep 3; shot 09-todo; tap "Allow all the time"; adb shell input keyevent BACK; sleep 4; shot 10-listo; frente listo
  tap "Ver cómo se usa"; sleep 9; for n in 1 2 3 4 5 6 7 8; do shot 1$n-paso; [ $n = 8 ] && tap "Listo" || tap "Siguiente"; done; shot 20-fin; frente fin
  tap "Todas las apps"; sleep 1; shot 21-cajon; tap "Configuración"; sleep 7; shot 22-config; frente config; tap "Ajustes"; sleep 1; shot 23-ajustes; tap "Tutorial"; sleep 3; shot 24-tutorial; tap "Misiones"; shot 25-misiones; tap "Abrir Misiones"; sleep 3; frente misiones; adb shell input keyevent BACK; sleep 2; frente vuelta; tap "Subte y colectivos"; tap "Buscar una línea"; sleep 6; shot 26-linea; frente linea; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 3; frente atras; shot 27-atras
  tap "Recorrido por el inicio"; sleep 4; shot 28-otra; tap "Siguiente"; adb shell input keyevent HOME; sleep 2; shot 29-corte; adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/.SettingsActivity >/dev/null; sleep 5; frente reabrir
 else
  tap "Permitir ubicación"; tap "Don’t allow"; sleep 1; shot 01-no; tap "Permitir ubicación"; tap "Don’t allow"; sleep 1; shot 02-bloqueado; tap "Abrir los permisos"; sleep 3; frente permisos; adb shell input keyevent BACK; sleep 2; tap "Ahora no"; shot 03-inicio
  tap "Usarlo como mi inicio"; sleep 3; tap "Cancel"; sleep 2; shot 04-cancelado; tap "Abrir los ajustes de inicio"; sleep 4; shot 05-sistema; adb shell input keyevent BACK; sleep 2; tap "Ahora no"; tap "Me quedo con este"; tap "Ahora no"; sleep 1; shot 06-listo; quien nada
  tap "Ver cómo se usa"; sleep 9; frente vista; for n in 1 2 3 4 5 6 7 8; do shot 1$n-paso; [ $n = 5 ] && { adb shell input keyevent POWER; sleep 2; adb shell input keyevent POWER; adb shell wm dismiss-keyguard; sleep 4; }; [ $n = 8 ] && tap "Listo" || tap "Siguiente"; done; adb shell input keyevent BACK; sleep 3; frente atras; shot 20-atras; quien nada2
  adb shell input keyevent HOME; sleep 3; frente home; adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/.SettingsActivity >/dev/null; sleep 6; frente segunda; shot 21-segunda
  tap "Ajustes"; tap "Primeros pasos"; sleep 2; shot 22-otra; tap "Ahora no"; tap "Usarlo como mi inicio"; sleep 3; tap "Mapa Vivo"; tap "Set as default"; sleep 6; quien elegido; frente elegido; adb shell input keyevent BACK; sleep 2; adb shell input keyevent HOME; sleep 4; frente final; shot 23-final
 fi
elif [ "$MODO" = packs ] || [ "$MODO" = packs2 ] || [ "$MODO" = packs3 ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 2
 L="los_santos old_west night_city pixel green_terminal san_andreas heat rivia vice_coast liberty ctos hyrule skyrim lands_between"; [ "$MODO" = packs3 ] && L="leonida_noche green_terminal mojave"; [ "$MODO" = packs2 ] && L="horizon assassin far_cry ghost bridges horizon_wilds spider hogwarts starfield kingdom saints just_cause mafia"
 for w in $L; do adb shell am force-stop $P; mundo $w; adb shell input keyevent HOME; sleep 11; shot p-$w; done
 tap "Todas las apps"; sleep 1; shot q1-cajon; adb shell input keyevent BACK; sleep 1; adb shell input swipe 540 1250 540 1250 900; sleep 2; tap "Íconos de las apps"; sleep 2; shot q2-panel; tap "Íconos de GTA 5"; tap "Íconos de GTA 6"; sleep 5; shot q3-gta6; tap "Colores"; sleep 3; shot q4-colores; tap "~, los de esta paleta"; sleep 5; shot q5-propio; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep icon_
elif [ "$MODO" = notas ] || [ "$MODO" = notas2 ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 2; adb shell input keyevent HOME; sleep 12
 notas(){ echo "[notas $1] $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | sed 's/&quot;/"/g' | grep -o 'notes_json">[^<]*')"; }
 tap "Todas las apps"; sleep 1; shot 00-cajon; tap "Notas"; sleep 2; shot 01-vacia; tap "Nueva nota"; sleep 2; shot 02-nueva; adb shell input text "Por%sel%stermotanque"; sleep 2; adb shell input tap 300 345; sleep 1; adb shell input text "Llamar%sal%splomero"; sleep 1; shot 03-escrita; tap "Fijar arriba"; tap "Color"; shot 04-color; tap "Color de la nota 4"; shot 05-color; tap "Volver"; sleep 2; frente lista; notas una
 tap "Nueva lista"; sleep 2; enter(){ if [ "$MODO" = notas2 ]; then adb shell input tap 970 2175; else adb shell input keyevent 66; fi; sleep 1; }; adb shell input text pan; sleep 1; enter; adb shell input text leche; sleep 1; enter; [ "$MODO" = notas2 ] && { enter; adb shell input keyevent 67; sleep 1; shot 06b-borrado; }; adb shell input text yerba; sleep 1; shot 06-lista; tap "Tildar"; sleep 1; shot 07-tildada; notas antes; adb shell input keyevent HOME; sleep 3; notas salir
 tap "Todas las apps"; tap "Notas"; sleep 2; frente vuelve; shot 08-vuelve; tap "Volver"; sleep 1; shot 09-dos; tap "Llamar al plomero"; sleep 2; shot 10-abierta; tap "Pasar a lista"; sleep 1; shot 11-alista; tap "Crear misión"; sleep 2; shot 12-mision; tap "Guardar"; sleep 2; shot 13-creada; tap "Compartir"; sleep 3; shot 14-compartir; adb shell input keyevent BACK; sleep 2; tap "Volver"; frente lista2; tap "Buscar nota"; adb shell input text yerba; sleep 1; shot 15-busca; notas dos; adb shell input keyevent BACK; sleep 1; tap "pan"; sleep 2; tap "Borrar nota"; sleep 1; shot 16-borrar; tap "Borrar"; tap "BORRAR"; sleep 2; shot 17-queda; notas final; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -o 'missions_json.*' | cut -c1-200
elif [ "$MODO" = transporte ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell am force-stop $P; [ "$(adb shell getprop ro.build.version.sdk | tr -d "\r")" = 33 ] && PAL=leonida_noche; mundo ${PAL:-leonida_misiones}; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 2; adb shell input keyevent HOME; sleep 14; shot 00-inicio
 tap "Recorridos del subte"; sleep 3; shot 01-subte; tap "Líneas de colectivo"; sleep 2; shot 02-buscador; tap "Buscar línea o lugar"; adb shell input keyevent 13; sleep 1; adb shell input keyevent 7; sleep 2; shot 03-busca; tap "Línea 60"; sleep 5; shot 04-entera; tap "^Directo"; sleep 4; shot 05-ramal; tap "Ir a la parada más cercana"; sleep 5; shot 06-parada; adb shell input keyevent BACK; sleep 2; shot 07-mapa
 tap "Volver a mi ubicación"; sleep 3; shot 08-aca; tap "Líneas de colectivo"; sleep 2; tap "Buscar otra línea"; sleep 2; tap "Línea B"; sleep 4; shot 09-lineab; tap "Callao"; sleep 4; shot 10-callao; adb shell input tap 540 1200; sleep 4; shot 11-estacion; tap "115"; sleep 4; shot 11b-chip; adb shell input keyevent BACK; sleep 1
 adb shell am start -n $P/.SettingsActivity >/dev/null; sleep 8; shot 12-app; tap "Buscar dirección"; adb shell input text 152; adb shell input keyevent 66; sleep 3; shot 13-app152; tap "Línea 152"; sleep 4; shot 14-app152; adb shell input keyevent BACK; sleep 1; tap "Usar como fondo"; sleep 6; shot 15-fondo; adb shell input keyevent HOME; sleep 3
 tap "Líneas de colectivo"; sleep 2; tap "Quitar del mapa"; sleep 2; tap "Recorridos del subte"; sleep 3; shot 16-sin; echo "pid $(adb shell pidof $P)"
 adb emu geo fix -58.60 -34.90 >/dev/null; sleep 6; tap "Recorridos del subte"; sleep 5; shot 17-lejos
elif [ "$MODO" = marcas ]; then
 python3 - <<'Q'
import json,html,re
pl=[{"id":11,"n":"Casa de Juan","la":-34.6085,"lo":-58.3635,"k":"AMIGOS"},{"id":12,"n":"Trabajo","la":-34.55,"lo":-58.3645,"k":"TRABAJO"},{"id":13,"n":"Lejos","la":-27.4692,"lo":-58.8306,"k":"FAMILIA"}]
ms=[{"id":1,"t":"Devolver el taladro","p":2,"done":False,"place":11},{"id":2,"t":"Comprar pintura","p":3,"done":False,"la":-34.6075,"lo":-58.3645}]
q=lambda o:html.escape(json.dumps(o))
s=open('p.xml').read(); s=re.sub(r'<string name="places_json">.*?</string>','',s)
open('m.xml','w').write(s.replace('<map>','<map><string name="places_json">%s</string><string name="missions_json">%s</string>'%(q(pl),q(ms)),1))
Q
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 da(){ echo "[datos $1] $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | sed 's/&quot;/"/g' | grep -oE 'name="(places_json|missions_json)">[^<]*')"; }
 adb shell am force-stop $P; seed m.xml; abrir 12; shot 00-mapa; tap "Inclinar el mapa"; sleep 3; shot 00b-3d; tap "Inclinar el mapa"; sleep 3; adb shell input tap 785 1200; sleep 2; shot 01-lugar; tap "Editar lugar"; sleep 1; shot 02-editar; tap "~Familia"; tap "Guardar lugar"; da editado
 adb shell input tap 785 1200; sleep 2; tap "Nueva misión acá"; adb shell input text "Llevar facturas"; tap "Guardar"; sleep 1; da nueva; adb shell input tap 785 1200; sleep 2; shot 03-dos; tap "Cumplir Devolver el taladro"; sleep 1; shot 04-cumplida; da cumplida; adb shell input keyevent BACK; sleep 1
 adb shell input tap 540 845; sleep 2; shot 05-mision; tap "Cumplir misión"; sleep 1; shot 06-sin; da mision; adb shell input tap 540 75; sleep 2; shot 07-borde; adb shell input keyevent BACK; sleep 1
 adb shell input tap 300 1500; sleep 2; shot 08-vacio; adb shell input keyevent BACK; sleep 1
 fijar "" "Home screen"; sleep 10; shot 09-fondo; adb shell input tap 785 1200; sleep 6; frente fondo; shot 10-desde-fondo; tap "Borrar lugar"; sleep 1; shot 11-borrar; tap "BORRAR"; tap "Borrar"; sleep 1; da borrado; shot 12-borrado
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 14; shot 13-inicio; adb shell input tap 785 1180; sleep 2; shot 14-inicio-mision; adb shell input tap 965 1130; sleep 4; shot 14b-app; frente app; adb shell input keyevent HOME; sleep 3; shot 15-cerrado
 menu(){ adb shell input swipe ${1:-540} 1000 ${1:-540} 1000 900; sleep 2; }
 menu; shot 16-menu; tap "Ajustar la cámara"; shot 17-camara; adb shell input keyevent BACK; sleep 1
 for l in Izquierda Barra Grilla Rueda; do menu; tap "Orden y tamaño de las apps"; tap $l; sleep 1; adb shell input keyevent BACK; sleep 1; menu; shot 18-$l; adb shell input keyevent BACK; sleep 1; done
elif [ "$MODO" = historias ] || [ "$MODO" = progreso ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 python3 - <<'Q'
import html,json,time,math
now=int(time.time()*1000); D=86400000; H=3600000
s=lambda n,*x:{"n":n,"s":[list(a) for a in x]}
g=[]
for i,k in enumerate((1,3,6,8,10,13,15,17,20,24,27,31,34,38,41,45,48,52)):
    w=40+(18-i)*1.25
    g.append({"id":now-k*D-H,"n":"Torso" if i%2 else "Piernas","s":2700+60*i,"h":9,"v":int(w*27*2),"l":[s("Press de banca",(10,w),(9,w),(8,w)),s("Jalón al pecho",(12,w-5),(12,w-5)),s("Plancha",(30+18-i,0),(35,0))]+([s("Sentadilla",(10,w+20),(8,w+20))] if i%2==0 else [])})
u=[{"id":now-k*D-2*H,"k":q,"s":t,"m":m,"g":0,"km":[]} for k,q,t,m in ((2,"CORRER",1750,5020),(5,"BICI",3000,15200),(8,"CAMINAR",2400,3100),(9,"CORRER",1500,4000),(16,"CORRER",2900,8000),(30,"CORRER",1800,4500),(44,"CAMINAR",3000,4000))]
q=lambda o:html.escape(json.dumps(o))
open('e.xml','w').write('<map><string name="gimnasio">%s</string><string name="salidas">%s</string></map>'%(q(g),q(u)))
G=[{"id":"m%d"%i,"at":now-d*D-i,"n":n,"r":25,"st":t} for i,(d,n,t) in enumerate([(4,"Leer","CONCENTRACION"),(7,"Mandado","CALLE"),(11,"Mandado","CALLE"),(12,"Leer","CONCENTRACION")])]
st=[{"id":now-4*D,"p":"fierros","t":"Fierros","st":"FUERZA","en":1,"de":now-4*D,"fin":0,"c":[{"t":"Armá tu rutina en Entrenar"},{"t":"El primer entrenamiento","a":{"g":"GYM","x":1}},{"t":"Agarrarle el ritmo","a":{"g":"GYM","x":3}},{"t":"Batí un récord en cualquier ejercicio"},{"t":"Ya sos parte del lugar","a":{"g":"GYM","x":6}}]}]
day=(now-3*H)//D
b={"PESO":[[day-k,80-(60-k)*0.06+math.sin(k)*0.4] for k in (60,50,41,33,25,18,11,4)],"CINTURA":[[day-20,91],[day-3,88.5]]}
open('f.xml','w').write('<map><string name="ganado">%s</string><string name="historias">%s</string><string name="cuerpo">%s</string></map>'%(q(G),q(st),q(b)))
Q
 [ "$MODO" = progreso ] && { adb shell am force-stop $P; sed 's/leonida_noche/'"${PAL:-leonida_noche}"'/' p.xml > q.xml; seed q.xml; }
 for f in e:entrenar f:ficha; do adb push -q ${f%%:*}.xml /data/local/tmp/x.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/${f#*:}.xml' < /data/local/tmp/x.xml"; done
 fin(){ for k in 1 2 3; do adb shell input swipe 540 1500 540 500 200; done; sleep 2; }
 j_(){ echo "[ficha $1] $(adb shell "run-as $P cat shared_prefs/ficha.xml" | sed 's/&quot;/"/g' | tr -d '\n' | python3 -c "
import sys,re,json
t=sys.stdin.read(); v=lambda k:json.loads((re.search(r'name=.%s.>(.*?)</string>'%k,t) or [0,'[]'])[1])
print('premios',[(x['id'][:1]+x['id'][-3:],x['n'],x['r']) for x in v('ganado') if x['id'][0] in 'rch'],'contratos',v('contratos'),'historias',[(x['t'],x['en'],x['fin']>0) for x in v('historias')])")"; }
 if [ "$MODO" = historias ]; then
  adb shell am start -n $P/.MissionsActivity >/dev/null 2>&1; sleep 4; shot 00-semana; j_ inicio; tap "Historias"; shot 01-historias; baja; shot 02-abajo; tap "Base de operaciones"; shot 03-vista; tap "Empezar la historia"; sleep 1; shot 04-empezada; tap "Base de operaciones"; shot 05-hoja; adb shell input keyevent BACK; sleep 1
  tap "Semana"; baja; shot 06-semana; tap "Cumplir Sacá lo que no usás"; shot 07-cumplida; j_ capitulo; sleep 3; tap "Todas"; tap "Reabrir Sacá lo que no usás"; sleep 1; j_ reabierta; shot 08-reabierta; tap "Cumplir Sacá lo que no usás"; j_ otravez
  for m in "Ordená tu cuarto" "Limpiá la cocina a fondo" "Arreglá eso que está roto" "Invitá a alguien a la base"; do sleep 3; tap "Cumplir $m"; done; shot 09-terminada; j_ terminada
  adb shell input swipe 540 1000 540 2000 200; tap "Historias"; sleep 1; tap "^Cambiar contrato"; shot 10-cambiar; tap "CAMBIAR"; tap "Cambiar"; sleep 1; shot 11-cambiado; j_ cambiado
  fin; tap "Crear la mía"; tap "Nombre (ej. Mudanza)"; adb shell input text "Mudanza"; tap "Un capítulo por renglón"; adb shell input text "Cajas"; adb shell input keyevent 66; adb shell input text "Flete"; sleep 1; shot 12-crear; adb shell input keyevent BACK; sleep 1; tap "Carisma"; tap "Empezar la historia"; sleep 1; shot 13-creada; j_ creada; fin; tap "Mudanza"; shot 14-mia; tap "Abandonar historia"; tap "ABANDONAR"; tap "Abandonar"; sleep 1; j_ abandonada; baja; baja; shot 15-final; tap "Semana"; tap "Sugeridas"; tap "Carisma"; shot 16-sugeridas
 else
  adb shell am start -n $P/.TrainActivity >/dev/null 2>&1; sleep 5; tap "Progreso"; sleep 1; shot 00-progreso; tap "Kilos"; shot 01-kilos; tap "Kilómetros"; adb shell input tap 300 1150; sleep 1; shot 02-km; tap "Minutos"; shot 03-min; baja; shot 04-records; baja; shot 05-ejercicios; baja; tap "Press de banca"; sleep 1; shot 06-press; tap "1RM estimado"; shot 07-1rm; adb shell input swipe 540 1900 540 900 500; sleep 1; shot 08-press-abajo; adb shell input tap 400 1000; sleep 1; shot 09-toque; adb shell input keyevent BACK; sleep 1; tap "Plancha"; shot 10-plancha; adb shell input keyevent BACK
  adb shell am start -n $P/.PlayerActivity >/dev/null 2>&1; sleep 4; shot 11-ficha; baja; baja; shot 12-cuerpo; tap "^Peso: "; shot 13-peso; tap "Anotar hoy"; sleep 1; for k in 1 2 3 4 5; do adb shell input keyevent 67; done; adb shell input text "75.5"; tap "Listo"; sleep 1; shot 14-anotado; adb shell input keyevent BACK; sleep 1; adb shell input swipe 540 1500 540 1000 600; sleep 2; tap "Pulso: sin anotar"; sleep 1; adb shell input text "62"; shot 15-pulso; tap "Listo"; sleep 1; shot 16-cuerpo; baja; shot 17-numeros; adb shell "run-as $P cat shared_prefs/ficha.xml" | sed 's/&quot;/"/g' | grep -oE '"peso":[0-9.]*|"PULSO[^}]*'
 fi
elif [ "$MODO" = niebla ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 python3 - <<'Q'
import re
s=open('p.xml').read(); import html,json
m=re.search(r'name="places_json">([^<]*)<',s); l=json.loads(html.unescape(m[1])) if m else []
l=[x for x in l if x.get('k')!='CASA']+[{"id":77,"n":"Casa","la":-34.6085,"lo":-58.3645,"k":"CASA"}]
j=html.escape(json.dumps(l))
s=s.replace(m[0],'name="places_json">%s<'%j) if m else s.replace('<map>','<map><string name="places_json">%s</string>'%j)
open('p.xml','w').write(s)
Q
 mundo leonida_noche 15.6 -34.6085 -58.3645
 nb(){ echo "[niebla $1] $(adb shell "run-as $P cat files/niebla.json" | python3 -c "
import sys,json,base64
o=json.loads(sys.stdin.read()); print(o['dia'],'hoy',o['hoy'],'secciones',sum(sum(v[1::2]) for v in o.get('secciones',{}).values()))") $(adb shell "run-as $P cat shared_prefs/ficha.xml" | sed 's/&quot;/"/g' | grep -o '"id":"z[^}]*')"; }
 anda(){ for k in $(seq 0 $5); do adb emu geo fix $(python3 -c "print('%.6f %.6f'%($1+($3-$1)*$k/$5,$2+($4-$2)*$k/$5))") >/dev/null; sleep ${6:-5}; done; }
 python3 - <<'Q'
import json,base64,math,struct
n=1<<20; x0=int((-58.3645+180)/360*n); s=math.sin(math.radians(-34.6085)); y0=int((.5-math.log((1+s)/(1-s))/(4*math.pi))*n); b={}
for i in range(60):
    for j in range(4):
        x,y=x0+i,y0+j; k='%d_%d'%(x>>6,y>>4); b.setdefault(k,[0]*16)[y&15]|=1<<(x&63)
json.dump({'dia':'2026-12-30','hoy':240,'pintado':0,'visto':{k:base64.b64encode(struct.pack('>16Q',*v)).decode().rstrip('=') for k,v in b.items()}},open('nb.json','w'))
Q
 adb push -q nb.json /data/local/tmp/nb.json; adb shell "run-as $P sh -c 'mkdir -p files; cat > files/niebla.json' < /data/local/tmp/nb.json"
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 22; shot 00-apagado
 menu(){ adb shell input swipe 700 1250 700 1250 900; sleep 2; }
 menu; tap "Niebla de guerra"; shot 00b-panel; tap "~Tapar lo que no conozco"; sleep 4; shot 00c-prendida; nb prendida; adb shell input keyevent BACK; sleep 2; shot 00d-tapado
 anda -58.3645 -34.6085 -58.3645 -34.6040 16; shot 01-camine; nb camine
 anda -58.3645 -34.6040 -58.3600 -34.6040 13; anda -58.3600 -34.6040 -58.3600 -34.6085 16; shot 02-vuelta; nb vuelta
 anda -58.3600 -34.6085 -58.3400 -34.6085 6 3; nb auto; shot 03-auto
 adb emu geo fix -58.3620 -34.6060 >/dev/null; sleep 6; menu; shot 04-menu; tap "Niebla de guerra"; shot 05-panel; tap "~Tapar lo que no conozco"; sleep 5; adb shell input keyevent BACK; sleep 2; shot 06-sin
 menu; tap "Niebla de guerra"; tap "~Tapar lo que no conozco"; adb shell input tap $(seek "Cuánto tapa" 0.95); sleep 2; shot 07-oscuro; adb shell input keyevent BACK; sleep 5; shot 07b-queda; cpu inicio
 adb shell am start -n $P/.PlayerActivity >/dev/null 2>&1; sleep 4; baja; baja; shot 08-ficha; tap "Exploración"; sleep 1; shot 09-desde-ficha; adb shell input keyevent HOME; sleep 2
 for w in leonida_misiones green_terminal mojave pixel; do adb shell am force-stop $P; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" > v.xml; sed -i -E 's#<string name="world">[^<]*<#<string name="world">'$w'<#; s#name="niebla_densidad" value="[^"]*"#name="niebla_densidad" value="0.78"#' v.xml; adb push -q v.xml /data/local/tmp/p.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; adb shell input keyevent HOME; sleep 14; shot 10-$w; done
 menu; tap "Niebla de guerra"; tap "~Marcar lo que ya conozco"; sleep 9; shot 20-marcar; frente marcar
 adb shell input tap 540 700; sleep 2; shot 20b-toque; nb toque; adb shell input swipe 800 900 300 500 500; sleep 2; shot 20c-movido; nb movido
 tap "Destapar"; adb shell input swipe 200 500 900 900 900; sleep 2; shot 21-trazo; nb trazo; tap "Grueso"; adb shell input swipe 250 1100 800 1100 700; sleep 2; shot 22-grueso; tap "Tapar"; tap "Fino"; adb shell input swipe 300 1000 750 1200 700; sleep 2; shot 23-tapar; nb tapar
 tap "Deshacer"; sleep 1; shot 24-deshacer; nb deshacer; tap "Destapar mi barrio"; sleep 2; shot 25-barrio; nb barrio; tap "Mover"; tap "Buscar un lugar"; shot 26-buscar; tap "Ciudad, barrio o dirección"; adb shell input text "Mendoza"; tap "Buscar"; sleep 4; shot 27-resultados; tap "^Mendoza, Capital"; sleep 8; shot 28-mendoza; tap "Destapar todo lo que se ve"; sleep 2; shot 29-todo; nb todo; tap "Listo"; sleep 3; shot 29b-vuelta; frente vuelta
 abrir 8; shot 11-app; tap "Ajustes"; tap "Mapa"; shot 12-ajustes; tap "Niebla de guerra"; shot 13-panel-app; tap "Volver a tapar todo"; sleep 1; shot 14-pregunta; adb shell input keyevent BACK; adb shell input keyevent BACK; sleep 1
 fijar "" "Home screen"; sleep 8; shot 15-fondo
elif [ "$MODO" = caminar ]; then
 mundo leonida_noche 16 -34.6085 -58.3645; sed -i 's#<map>#<map><boolean name="niebla" value="true" />#' n.xml; seed n.xml
 cu(){ echo "[cuadritos $1] $(adb shell "run-as $P cat files/niebla.json" | python3 -c "
import sys,json,base64
o=json.loads(sys.stdin.read()); print(o['hoy'],o.get('secciones'))")"; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 18
 for k in $(seq 0 30); do adb emu geo fix -58.3645 $(python3 -c "print('%.6f'%(-34.6085+$k*0.0002))") >/dev/null; sleep 4; [ $((k%10)) = 0 ] && cu $k; done; sleep 6; cu final; shot 00-camine
elif [ "$MODO" = acomodar ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 mundo leonida_noche 16 -34.6085 -58.3645
 pon(){ adb shell am force-stop $P; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" > v.xml; python3 - "$@" <<'Q'
import sys,re
s=open('v.xml').read()
for a in sys.argv[1:]:
    k,v=a.split('='); s=re.sub(r'\s*<(string|boolean|float) name="%s"[^\n]*'%k,'',s)
    t='<boolean name="%s" value="%s" />' if v in('true','false') else '<float name="%s" value="%s" />' if re.match(r'^[0-9.]+$',v) else '<string name="%s">%s</string>'
    s=s.replace('<map>','<map>\n'+t%(k,v),1)
open('v.xml','w').write(s)
Q
 adb push -q v.xml /data/local/tmp/p.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; adb shell input keyevent HOME; sleep 11; }
 menu(){ adb shell input swipe 620 900 620 900 900; sleep 2; }
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 20; shot 00-igual
 menu; tap "Orden y tamaño de las apps"; sleep 1; shot 01-panel; tap "Centro"; sleep 1; shot 02-panel-centro; tap "Arriba"; sleep 1; shot 03-panel-arriba; tap "~Plegarlos"; sleep 1; shot 04-panel-plegado; adb shell input keyevent BACK; sleep 2; shot 05-centro
 menu; tap "Orden y tamaño de las apps"; adb shell input swipe 540 1900 540 1500 300; sleep 1; adb shell input tap $(seek "Tamaño de los botones" 0.02); sleep 1; shot 05b-chicos; adb shell input tap $(seek "Tamaño de los botones" 0.98); sleep 1; shot 05c-grandes; adb shell input keyevent BACK; sleep 1; tap "Botones del mapa"; shot 05d-grandes; tap "Guardar los botones"; menu; tap "Orden y tamaño de las apps"; adb shell input swipe 540 1900 540 1500 300; sleep 1; adb shell input tap $(seek "Tamaño de los botones" 0.02); adb shell input keyevent BACK; sleep 1; adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull -q /sdcard/u.xml u.xml; b=$(python3 -c "
import re
for n in re.findall(r'<node [^>]*>',open('u.xml').read()):
    if 'Botones del mapa' in n: a=list(map(int,re.findall(r'\d+',re.search(r'bounds=\"([^\"]*)',n).group(1)))); print((a[0]+a[2])//2,a[1]-12); break"); echo "borde $b"; adb shell input tap $b; sleep 1; shot 05e-borde; tap "Guardar los botones"
 tap "Botones del mapa"; shot 06-desplegado; sleep 9; shot 07-plegado-solo; tap "Botones del mapa"; tap "Ajustar la cámara"; sleep 1; shot 08-camara; adb shell input keyevent BACK; sleep 1
 tap "Todas las apps"; sleep 1; shot 09-cajon; adb shell input keyevent BACK; sleep 1
 menu; tap "Orden y tamaño de las apps"; tap "Izquierda"; tap "Abajo"; sleep 1; adb shell input keyevent BACK; sleep 2; shot 10-izquierda; tap "Botones del mapa"; shot 11-izq-desplegado; adb shell input swipe 600 900 400 700 400; sleep 2; shot 12-movido; menu; shot 13-izq-menu; tap "Reloj"; sleep 1; shot 14-reloj; tap "Derecha"; sleep 1; shot 15-reloj-der; tap "Gigante"; sleep 1; shot 16-gigante; adb shell input keyevent BACK; sleep 1
 adb shell am start -n $H --ez recorrido true >/dev/null 2>&1; sleep 4; for i in 1 2 3 4 5; do tap "Siguiente"; done; shot 17-recorrido-botones; tap "Siguiente"; shot 18-recorrido-cajon; tap "Siguiente"; tap "Listo"; sleep 1; shot 19-fin
 n=20; for c in "DERECHA GIGANTE DERECHA 1.25 true false" "DERECHA SEMANA IZQUIERDA 1.25 true false" "CENTRO SEMANA DERECHA 1 false false" "CENTRO FECHA IZQUIERDA 0.8 true true" "BARRA COSTADO DERECHA 1 true false" "GRILLA COSTADO IZQUIERDA 1 false true" "RUEDA FECHA DERECHA 0.8 true false"; do set -- $c; pon apps_layout=$1 clock_style=$2 clock_side=$3 clock_size=$4 tools_top=$5 tools_fold=$6; shot $n-$1-$2-$3; n=$((n+1)); done
 pon apps_layout=CENTRO apps_size=1.4 world=green_terminal; shot 30-centro-grande; pon apps_layout=CENTRO apps_size=0.7; shot 31-centro-chico
 pon clock=true clock_style=GIGANTE clock_side=DERECHA; fijar "" "Home screen"; sleep 6; shot 32-fondo
elif [ "$MODO" = ayuda ]; then
 [ "$V" = b ] && for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k 1; done
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 mundo leonida_noche 15.6 -34.6085 -58.3645; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 18
 for n in 1 2 3 4 5 6; do adb shell input swipe 620 900 620 900 900; sleep 2; tap "Avisos y música"; tap "Dar el permiso"; sleep 2; adb shell input keyevent BACK; sleep 1; shot $n-a1; sleep 2; shot $n-a3; sleep 4; shot $n-a7; adb shell input keyevent BACK; sleep 1; done
elif [ "$MODO" = avisos ]; then
 pon(){ adb shell am force-stop $P; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" > v.xml; python3 - "$@" <<'Q'
import sys,re
s=open('v.xml').read()
for a in sys.argv[1:]:
    k,v=a.split('='); s=re.sub(r'\s*<(string|boolean|float) name="%s"[^\n]*'%k,'',s)
    t='<boolean name="%s" value="%s" />' if v in('true','false') else '<float name="%s" value="%s" />' if re.match(r'^[0-9.]+$',v) else '<string name="%s">%s</string>'
    s=s.replace('<map>','<map>\n'+t%(k,v),1)
open('v.xml','w').write(s)
Q
 adb push -q v.xml /data/local/tmp/p.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; adb shell input keyevent HOME; sleep 11; }
 menu(){ adb shell input swipe 620 900 620 900 900; sleep 2; }
 so(){ adb shell am start-foreground-service -n com.example.sonador/.S --es que "$1" --es n "${2:-0}" >/dev/null; sleep 3; }
 lis(){ echo "[permiso $1] $(adb shell settings get secure enabled_notification_listeners)"; }
 ord(){ echo "[ordenes $1] $(adb logcat -d -s Sonador | grep -o 'orden .*' | tr '\n' ';')"; }
 dic(){ adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; echo "[dice $1] $(adb shell cat /sdcard/u.xml | grep -oE 'content-desc="[^"]*(aviso|Pausar|Seguir la|siguiente|,)[^"]*"' | tr '\n' ' ')"; }
 adb install -g out/sonador.apk >/dev/null; adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; adb shell pm grant com.google.android.apps.messaging android.permission.POST_NOTIFICATIONS; sleep 3
 mundo leonida_misiones 15.6 -34.6085 -58.3645; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 16
 menu; shot 00-menu; tap "Avisos y música"; shot 01-pedir; tap "Dar el permiso"; sleep 2; shot 02-android; frente permiso; adb shell input keyevent BACK; sleep 2; shot 03-sindar; tap "Probar de nuevo"; sleep 2; tap "~llow notification access"; sleep 2; shot 04-confirma; tap "Allow"; sleep 2; lis dado; adb shell input keyevent BACK; sleep 2; frente vuelta; shot 05-panel; adb shell input keyevent BACK; sleep 1
 K=$(python3 -c "
import subprocess as s
def k(p):
    o=s.run(['adb','shell','cmd','package','resolve-activity','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER',p],capture_output=True,text=True).stdout.split()[-1]; a,b=o.split('/'); return a+'/'+(a+b if b[0]=='.' else b)
print('['+','.join('&quot;'+k(p)+'&quot;' for p in ('com.google.android.apps.messaging','com.example.sonador','com.android.chrome','com.google.android.dialer','com.android.settings'))+']')"); echo "$K"
 pon side_apps="$K"; so nada; so avisos 3; adb emu sms send 5551234 "hola"; sleep 6; shot 10-suena; dic suena
 tap "Canción siguiente"; shot 11-siguiente; ord sig; tap "Canción siguiente"; shot 12-sinartista; tap "Canción anterior"; tap "Pausar la música"; shot 13-pausa; ord pausa; tap "Seguir la música"; ord sigue; adb shell input tap 300 ${c#* }; sleep 3; frente reproductor; shot 14-reproductor; adb shell input keyevent HOME; sleep 3; cpu musica
 tap "Todas las apps"; sleep 1; shot 15-lista; adb shell input swipe 540 1700 540 900 400; sleep 1; shot 15b-lista; adb shell input keyevent BACK; sleep 1; menu; tap "Avisos y música"; tap "Número"; shot 16-numero; adb shell input keyevent BACK; sleep 1; so avisos 12; shot 17-muchos
 so sintapa; i=20; for e in CENTRO:0:leonida_noche IZQUIERDA:0:green_terminal BARRA:1:mojave RUEDA:0:pixel GRILLA:0:leonida_misiones DERECHA:1:leonida_noche; do IFS=: read a b m <<<"$e"; pon apps_layout=$a tools_top=$([ $b = 1 ] && echo true || echo false) world=$m; shot $i-$a-$m; i=$((i+1)); done; dic reinicio
 pon apps_size=1.4 show_hud=false tools_top=false; shot 30-sinmision; pon apps_size=1 show_hud=true; menu; tap "Apps"; sleep 2; shot 31-acomodar; adb shell input keyevent BACK; sleep 1
 so limpiar; shot 32-limpio; dic limpio; so avisos 2; menu; tap "Avisos y música"; tap "Música en el inicio"; tap "Sin marca"; adb shell input keyevent BACK; sleep 1; shot 33-nada; pon notice_mark=PUNTO music_bar=true
 adb install -r $APK >/dev/null; sleep 3; adb shell input keyevent HOME; sleep 14; dic actualizada; shot 34-actualizada
 adb shell cmd notification disallow_listener $P/$P.NoticeService; sleep 3; lis sacado; dic sacado; shot 35-sacado; adb shell cmd notification allow_listener $P/$P.NoticeService; sleep 4; dic devuelto
 so fin; sleep 2; shot 36-fin; dic fin; abrir 8; tap "Ajustes"; shot 40-ajustes; adb shell input keyevent BACK; sleep 1; adb shell am start -n $P/.GuideActivity >/dev/null 2>&1; sleep 4; baja; tap "Avisos y música"; sleep 1; shot 41-tutorial
 adb shell input keyevent HOME; adb shell cmd notification disallow_listener $P/$P.NoticeService; adb shell appops set $P ACCESS_RESTRICTED_SETTINGS deny; sleep 2; menu; tap "Avisos y música"; tap "Dar el permiso"; sleep 2; tap "~llow notification access"; sleep 2; shot 50-restringido; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 3; shot 51-ayuda; tap "Abrir la información de la app"; sleep 3; tap "More options"; sleep 1; shot 52-puntos; tap "Allow restricted settings"; sleep 2; shot 53-permitido; adb shell appops get $P ACCESS_RESTRICTED_SETTINGS
elif [ "$MODO" = clima ]; then
 for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k 1; done
 pon(){ adb shell am force-stop $P; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" > v.xml; python3 - "$@" <<'Q'
import sys,re
s=open('v.xml').read()
for a in sys.argv[1:]:
    k,v=a.split('='); s=re.sub(r'\s*<(string|boolean|float) name="%s"[^\n]*'%k,'',s)
    t='<boolean name="%s" value="%s" />' if v in('true','false') else '<float name="%s" value="%s" />' if re.match(r'^[0-9.]+$',v) else '<string name="%s">%s</string>'
    s=s.replace('<map>','<map>\n'+t%(k,v),1)
open('v.xml','w').write(s)
Q
 adb push -q v.xml /data/local/tmp/p.xml; adb shell "run-as $P sh -c 'cat > shared_prefs/mapa_vivo.xml' < /data/local/tmp/p.xml"; adb shell input keyevent HOME; sleep 11; }
 menu(){ adb shell input swipe 620 900 620 900 900; sleep 2; }
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 mundo leonida_misiones 15.6 -34.6085 -58.3645; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 22; shot 00-real
 echo "real $(adb shell run-as $P cat files/clima.json | head -c 700)"; adb logcat -d | grep " Clima" | tail -3
 cielo(){ python3 - "$1" "$2" <<'Q'
import json,sys,time,datetime as d
c=int(sys.argv[1]); day=int(sys.argv[2]); n=d.datetime.now(d.timezone.utc).replace(tzinfo=None).replace(minute=0,second=0,microsecond=0)
hs=[n+d.timedelta(hours=i) for i in range(30)]; ds=[n.date()+d.timedelta(days=i) for i in range(7)]; codes=[c,c,61,80,3,2,0,1,95,45,71]
json.dump({'cuando':int(time.time()*1000)-240000,'lat':-34.6085,'lon':-58.3645,'datos':{'utc_offset_seconds':0,
'current':{'temperature_2m':23.6,'apparent_temperature':25,'relative_humidity_2m':78,'is_day':day,'weather_code':c,'wind_speed_10m':19},
'hourly':{'time':[h.strftime('%Y-%m-%dT%H:%M') for h in hs],'temperature_2m':[24-i%9 for i in range(30)],'weather_code':[codes[i%11] for i in range(30)],'precipitation_probability':[(i*13)%100 for i in range(30)],'is_day':[int(6<h.hour<20) for h in hs]},
'daily':{'time':[str(x) for x in ds],'weather_code':[c,61,3,0,2,95,80],'temperature_2m_max':[29,26,24,30,33,31,27],'temperature_2m_min':[19,18,15,16,20,22,19],'precipitation_probability_max':[80,60,10,0,5,90,40]}}},open('cl.json','w'))
Q
 adb push -q cl.json /data/local/tmp/cl.json; adb shell am force-stop $P; adb shell "run-as $P sh -c 'cat > files/clima.json' < /data/local/tmp/cl.json"; adb shell input keyevent HOME; sleep ${3:-11}; }
 cielo 63 1; shot 01-lluvia; sleep 20; shot 01b-quieta; cielo 3 1; shot 02-nublado; cielo 45 1; shot 03-neblina
 adb shell input tap 540 470; sleep 2; shot 04-panel; adb shell input swipe 540 1900 540 900 700; sleep 2; shot 05-panel-abajo; tap "Ver cómo queda"; sleep 1; shot 06-muestras; tap "Tormenta"; sleep 2; shot 07-tormenta; adb shell input tap $(seek "Cuánto se nota" 0.98); sleep 1; shot 07b-fuerte; tap "Nublado"; sleep 1; adb shell input swipe 900 ${c#* } 200 ${c#* } 300; sleep 1; shot 07c-nublado; tap "Nieve"; sleep 2; shot 07d-nieve; adb shell input keyevent BACK; sleep 1; shot 08-real
 cielo 95 1; python3 -c "
import json; o=json.load(open('cl.json')); o['datos']['modelos']=[1.2,0,0,0]; o['datos']['current']['cloud_cover']=45; json.dump(o,open('cl.json','w'))"; adb push -q cl.json /data/local/tmp/cl.json; adb shell am force-stop $P; adb shell "run-as $P sh -c 'cat > files/clima.json' < /data/local/tmp/cl.json"; adb shell input keyevent HOME; sleep 11; shot 08a-noconfirma
 menu; tap "Clima"; tap "No está así"; shot 08b-corregir; tap "Despejado"; sleep 1; shot 08c-despejado; adb shell input keyevent BACK; sleep 2; shot 08d-inicio; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep weather_fixed; menu; tap "Clima"; tap "No está así"; tap "Pronóstico"; sleep 1; shot 08e-vuelve; adb shell input keyevent BACK; sleep 1; cielo 63 1
 menu; shot 09-menu; tap "Clima"; tap "~Mostrar el clima"; shot 10-apagado; adb shell input keyevent BACK; sleep 1; shot 11-sin; menu; tap "Clima"; tap "~Mostrar el clima"; adb shell input keyevent BACK; sleep 1; cpu lluvia
 i=20; for e in SEMANA:CENTRO:0 FECHA:IZQUIERDA:0 COSTADO:DERECHA:0 GIGANTE:IZQUIERDA:0 GIGANTE:DERECHA:0 COSTADO:IZQUIERDA:1; do IFS=: read a b c <<<"$e"; W=$([ $c = 1 ] && echo false || echo true); mundo leonida_noche 15.6 -34.6085 -58.3645; pon clock_style=$a clock_side=$b clock_week=$W; cielo 95 0; shot $i-$a-$b; i=$((i+1)); done
 for m in green_terminal mojave pixel leonida_misiones; do mundo $m 15.6 -34.6085 -58.3645; cielo 65 1 9; shot 3-$m; done
 abrir 8; shot 40-app; tap "Ajustes"; shot 41-ajustes; adb shell input keyevent BACK; sleep 1; pon clock=true; fijar "" "Home screen"; adb shell pm disable-user --user 0 $P/.HomeActivity >/dev/null 2>&1; sleep 7; shot 42-fondo
elif [ "$MODO" = contactos ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 adb push -q p.xml /data/local/tmp/p.xml
 co(){ echo "[contactos $1] $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep -E 'contacts_json|places_json' | sed 's/&quot;/"/g' | tr -d '\n' | cut -c1-900)"; }
 for d in "Ana Lopez|+541155550101" "Beto|1155550102"; do adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n: ; id=$(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id | tail -1 | sed 's/.*_id=//' | tr -d '\r'); adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'${d%|*}'"; adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:'${d#*|}' --bind data2:i:2"; done
 mundo leonida_misiones 15.6 -34.6085 -58.3645; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 14
 tap "Todas las apps"; sleep 1; shot 00-cajon; tap "Contactos"; sleep 3; frente contactos; shot 01-vacio
 tap "Nuevo contacto"; sleep 1; tap "Nombre"; adb shell input text "Juan%sPerez"; tap "Teléfono"; adb shell input text "1155550199"; sleep 1; shot 02-nuevo; adb shell input keyevent BACK; sleep 1; tap "Guardar"; sleep 1; shot 03-casa; co nuevo
 tap "Dirección (calle, número, ciudad)"; adb shell input text "Azopardo%s1200,%sBuenos%sAires"; tap "Buscar"; sleep 5; shot 04-resultados; adb shell input keyevent BACK; sleep 1; tap "Marcar en el mapa"; sleep 9; frente mira; shot 05-mira; tap "Marcar acá"; tap "Guardar acá"; sleep 3; frente vuelve; shot 06-lista; co marcada
 tap "Juan Perez"; shot 07-ficha; tap "Llamar a Juan Perez"; sleep 3; frente llamar; shot 08-llamar; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1; frente trasllamar; adb shell am start -n $P/.ContactsActivity >/dev/null 2>&1; sleep 2
 tap "Juan Perez"; tap "WhatsApp a Juan Perez"; sleep 1; shot 09-sinwhatsapp; tap "Juan Perez"; tap "Editar contacto"; tap "Familia"; shot 10-editar; tap "Guardar"; sleep 1; co familia
 tap "De la agenda"; sleep 4; frente agenda; shot 11-agenda; tap "^Ana Lopez"; sleep 3; shot 12-traido; tap "Guardar"; sleep 1; shot 13-casa-ana; adb shell input keyevent BACK; sleep 1; shot 14-lista; co traido
 tap "Ver la casa de Juan Perez"; sleep 8; frente mapa; shot 15-mapa; adb shell input keyevent BACK; sleep 1; tap "Contacto"; adb shell input keyevent BACK; sleep 1
 adb shell input keyevent HOME; sleep 5; shot 16-inicio; adb shell input tap 540 1200; sleep 2; shot 17-pin; tap "Abrir contacto"; sleep 3; frente desdepin; shot 18-abierto; adb shell input keyevent BACK; sleep 1
 tap "Buscar contacto"; adb shell input text "ana"; sleep 1; shot 19-busca; adb shell input keyevent BACK; adb shell am force-stop $P; adb shell am start -n $P/.ContactsActivity >/dev/null 2>&1; sleep 4; shot 20-reabre
 tap "Juan Perez"; tap "Editar contacto"; sleep 1; tap "Borrar contacto"; sleep 1; shot 21-borrar; tap "BORRAR"; tap "Borrar"; sleep 1; shot 22-borrado; co borrado
elif [ "$MODO" = menus ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 menu(){ adb shell input swipe 620 900 620 900 900; sleep 2; }
 cl(){ adb shell input swipe 200 300 200 300 900; sleep 2; }
 ti(){ echo "[reloj $1] $(adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep clock_ink | tr -d '\n')"; }
 mundo leonida_misiones 15.6 -34.6085 -58.3645; sed -i 's#<map>#<map><string name="clock_style">GIGANTE</string><string name="clock_side">IZQUIERDA</string>#' n.xml; seed n.xml
 adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 20; shot 00-inicio
 menu; shot 01-menu
 if [ "$V" != b ]; then
 tap "Orden y tamaño de las apps"; shot 02-dock; adb shell input keyevent BACK; sleep 1
 cl; shot 03-reloj; tap "Fondo"; shot 04-fondo; tap "Fondo: Sin fondo"; sleep 1; shot 05-sinfondo; tap "Fondo: azul noche"; sleep 1; tap "Hora"; tap "Hora: blanco"; sleep 1; shot 06-azul; tap "Minutos"; tap "Minutos: elegir otro color"; sleep 1; shot 07-otro; tap "#35ece2"; sleep 1; adb shell input tap $(seek "Brillo" 0.7); sleep 1; shot 08-turquesa; tap "Listo"; sleep 1; shot 09-vuelta; ti elegidos
 adb shell input swipe 300 1600 300 1600 50; for e in Semana Fecha Chico; do tap "$e"; sleep 1; shot 10-$e; done; tap "Minutos"; tap "Minutos: Auto"; tap "Gigante"; sleep 1; shot 11-auto; ti minauto; adb shell input keyevent BACK; sleep 1; shot 12-queda
 fijar "" "Home screen"; adb shell pm disable-user --user 0 $P/.HomeActivity >/dev/null 2>&1; sleep 8; shot 44-fondo
 else
 tap "Estilos y ajustes"; sleep 6; tap "Ajustes"; sleep 1; shot 20-ajustes; tap "Mapa"; shot 21-mapa; tap "Volver a Ajustes"; shot 22-vuelta; tap "Dock"; shot 23-dock; tap "Orden y tamaño de las apps"; sleep 4; frente orden; shot 24-orden; adb shell input keyevent BACK; sleep 1
 abrir 5; tap "Ajustes"; tap "Perfil"; shot 25-perfil; tap "Mi perfil"; sleep 3; frente perfil; shot 26-miperfil; adb shell input keyevent BACK; sleep 2; tap "Ajustes"; tap "Misiones"; shot 27-misiones; tap "Abrir Misiones"; sleep 3; frente misiones; adb shell input keyevent BACK; sleep 2; tap "Ajustes"; tap "Avanzada"; shot 28-avanzada; tap "Diagnóstico del fondo"; shot 29-diag; adb shell input keyevent BACK; sleep 1
 for e in "Elegir estilo" "Negocios en el mapa" "Líneas de colectivo y subte" "Clima" "Niebla de guerra" "Mapa sin internet"; do tap "Ajustes"; tap "Mapa"; tap "$e"; sleep 1; shot "30-${e%% *}"; adb shell input keyevent BACK; sleep 1; done; adb shell am force-stop $P; abrir 6
 tap "Ajustes"; tap "Reloj"; tap "Mostrar el reloj"; shot 40-reloj; adb shell input keyevent BACK; sleep 1; tap "Ajustes"; tap "Tutorial"; sleep 3; frente tutorial; tap "Clima"; shot 41-tutorial; adb shell input keyevent BACK; sleep 2
 tap "Elegir estilo"; sleep 1; tap "Personalizar este estilo"; sleep 2; baja; tap "^Color: "; sleep 1; shot 42-editor; tap "Listo"; sleep 1; shot 43-editor; adb shell input keyevent BACK; sleep 1
 fi
elif [ "$MODO" = sonidos ]; then
 adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton; sleep 3
 mundo green_terminal 15.6 -34.6085 -58.3645; adb shell pm enable --user 0 $H; adb shell cmd role add-role-holder android.app.role.HOME $P; sleep 3; adb shell input keyevent HOME; sleep 15
 su(){ echo "[suena $1] $(adb logcat -d | grep -o 'suena .*' | tail -n +$((N+1)) | sort | uniq -c | tr '\n' ';')"; N=$(adb logcat -d | grep -c 'suena '); }; N=0
 echo "timbre $(adb shell dumpsys audio | grep -m1 -i 'ringer mode')"; su arranque; tap "Todas las apps"; su cajon; adb shell input keyevent BACK; sleep 1
 adb shell am start -n $P/.MissionsActivity >/dev/null 2>&1; sleep 5; su misiones; tap "Nueva misión"; adb shell input text "Probar"; tap "Guardar"; sleep 2; su nueva; shot 00-misiones; baja; tap "Cumplir Probar"; sleep 2; su cumplida; shot 01-cumplida; adb shell dumpsys audio | grep -E 'SONIFICATION' | head -3
 abrir 6; tap "Ajustes"; shot 02-ajustes; tap "Sonidos"; sleep 1; shot 03-panel; su panel; tap "Escuchar Nivel"; su nivel; tap "Skyrim"; sleep 1; su skyrim; tap "Escuchar Zona"; su zona; tap "~También al tocar botones"; sleep 1; su x; tap "Escuchar Estrella"; su sintoque; shot 04-panel
 adb shell cmd audio set-ringer-mode VIBRATE; sleep 1; tap "Escuchar Estrella"; su vibrar; adb shell input keyevent BACK; sleep 1; tap "Ajustes"; tap "Avanzada"; tap "Sonidos"; sleep 1; shot 05-silencio; adb shell cmd audio set-ringer-mode NORMAL; sleep 1; tap "^Sonidos"; sleep 1; shot 06-apagado; su apagado
 adb shell am start -n $P/.GuideActivity >/dev/null 2>&1; sleep 4; baja; shot 07-tutorial; adb shell "run-as $P cat shared_prefs/mapa_vivo.xml" | grep sonidos
elif [ "$MODO" = ver ]; then
 abrir 12; tap "Usar como fondo"; sleep 5; shot 00-vista; tap "Set wallpaper"; tap "Home screen"; sleep 7; shot 01-volver; tap "Usar como fondo"; shot 02-yapuesto; adb shell input keyevent HOME; sleep 9; shot 03-inicio; cpu quieto
 adb shell screenrecord --time-limit 12 --size 540x1200 --bit-rate 3000000 /sdcard/v.mp4 & sleep 3; adb emu sensor set acceleration 6:5:5.5 >/dev/null; sleep 4; adb emu geo fix -58.3642 -34.6087 >/dev/null; wait; sleep 1; adb pull /sdcard/v.mp4 out/v.mp4 >/dev/null; shot 04-camine
 abrir 4; cpu tapado; tap "Usar como fondo"; tap "Elegirlo otra vez (inicio o bloqueo)"; sleep 5; adb shell input keyevent BACK; sleep 3; tap "Ajustes"; tap "Quieto"; tap "Suave"; adb shell input keyevent HOME; sleep 6; shot 06-suave; adb shell input keyevent POWER; sleep 3; adb shell input keyevent POWER; sleep 3; shot 07-bloqueo; adb shell wm dismiss-keyguard; sleep 4; shot 08-desbloqueo; adb shell "run-as $P cat shared_prefs/registro_fondo.xml"
else
 for n in 1 2 3 4; do fijar "" "Home screen"; done; fijar 01 "Home screen and lock screen"
fi
adb shell "ls /data/anr; for f in /data/anr/*; do grep -A45 '\"main\" prio' \$f | head -60; grep -A25 'RenderThread' \$f | head -50; done" > out/anr.txt 2>&1
adb logcat -d | grep -B400 -m1 'ANR in' > out/antes-anr.txt
adb logcat -d | grep -E "FATAL|MapaVivo|AndroidRuntime|WallpaperManagerService|ANR in|Reason:|DEBUG  :|service gone|crashed service|spent [0-9]+ms|Skipped" | grep -v "uiautomator\|Cannot extract\|WPMS" | tail -150 > out/log.txt
adb shell "dumpsys dropbox --print system_server_crash; dumpsys dropbox --print system_server_watchdog; dumpsys dropbox --print system_server_native_crash; dumpsys dropbox --print SYSTEM_TOMBSTONE" 2>&1 | head -c 60000 > out/sistema.txt; echo "sistema uptime $(adb shell ps -o etime= -p $(adb shell pidof system_server)) / $(adb shell uptime -p)"
echo "FATAL $(grep -c 'FATAL EXC' out/log.txt) ANR $(grep -c 'ANR in com.pron' out/log.txt) caidas $(grep -c 'service gone' out/log.txt)"
true
