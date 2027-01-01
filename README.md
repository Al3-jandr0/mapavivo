# Mapa Vivo

Fondo de pantalla animado para Android que muestra tu zona con los estilos de mapa
"de videojuego" de [Waypoint](https://github.com/the-geeky-couldron/waypoint) (27 mundos)
y cuatro paletas propias inspiradas en GTA VI: *Leonida: Día*, *Vice: Atardecer*, *Vice: Neón* y *Leonida: Playa*.

## Cómo funciona

- El fondo sigue tu ubicación y se mece al mover el celular, siempre con el norte arriba.
- Solo trabaja mientras se ve. Con otra app adelante o la pantalla apagada se apagan el mapa, la brújula
  y la ubicación. A la vista, dibuja solo si algo se movió, con un tope de 30 cuadros por segundo.
- Paralaje opcional: el mapa es más ancho que la pantalla y se desplaza al pasar de una
  pantalla de inicio a otra.
- Si no hay permiso de ubicación, usa la última zona guardada (o el Obelisco de Buenos Aires).
- `StillMap` pide a MapLibre un mapa más grande que la pantalla y lo mueve sobre la superficie del fondo. No usa
  un MapView en una pantalla virtual: en Android 16 eso congelaba la app y el sistema.

- Tocar un negocio en una parte vacía del inicio muestra su ficha, y desde ahí se abre en Google Maps. Depende de que
  el inicio del teléfono avise los toques al fondo (`COMMAND_TAP`). `ShopFinder` lee la tesela del mapa para saber qué hay ahí.

- Reloj opcional (`Ajustes > Reloj del inicio`): cuatro estilos, altura, tamaño y color, que se guarda aparte para cada paleta. No aparece en el bloqueo.
- Mapa sin internet (`Ajustes > Mapa sin internet`): guarda una zona de 5, 10 o 25 km, que sirve para todos los estilos. Cada descarga respeta los límites de [OpenFreeMap](https://openfreemap.org/tos/).
- Copia de seguridad en un archivo (`Ajustes > Copia de seguridad`). No incluye la última ubicación.

## Pantalla de inicio (a prueba)

Se prende en `Ajustes > Pantalla de inicio`. `HomeActivity` viene deshabilitada en el manifest para que instalar la app no
cambie nada. Si se cierra dos veces seguidas al arrancar, `HomeGuard` la abre sin mapa.

## Pantalla principal

El mapa ocupa toda la pantalla y es la vista previa del fondo:

- **Pellizcar** el mapa elige el zoom del fondo. **3D** lo inclina.
- **Paleta**: elegir estilo con miniaturas. **Flechas cruzadas**: estilo al azar.
- **Pin**: lugares importantes (también manteniendo apretado el mapa). **Bandera**: misiones.
- **Lupa** y **ubicación**: buscar una dirección o volver a donde estás.
- **Cámara**: guarda la vista como imagen (Android 10 o más nuevo).
- **Menú**: el resto de los ajustes y la lista de lugares.

## Personalizar un estilo

En la paleta, **Personalizar este estilo** abre el editor. Cada estilo guarda sus propios retoques:

- **Capas**: calles, nombres de calles, comercios, nombres de zonas, parques, edificios y edificios en 3D.
- **Tamaños**: ancho de las calles y altura de los edificios.
- **Colores**: agua, suelo, parques, edificios, calles, avenidas, autopistas, textos y tu posición.
- **Volver al original** borra los retoques de ese estilo.

## Lugares importantes, misiones y negocios

- **Lugares importantes** (pin): tu casa, la de amigos, el trabajo. Son puntos de color con su nombre.
- **Ficha** (`Ajustes > Ficha` o la lista de apps): las misiones cumplidas y los entrenamientos dan respeto, que define el rango, y suben cinco estadísticas. El nivel es la edad. Si hay misiones atrasadas aparecen estrellas, que solo avisan; el Refugio las congela junto con las estadísticas. Los números están en `Pay` y `Stars`, en `Player.kt`.
- **Misiones** (bandera): tareas pendientes o planes. Llevan prioridad de 1 a 3 corazones y, si querés, fecha y lugar
  (uno importante o cualquier punto del mapa). Se marcan como cumplidas a mano.
- **Tarjeta de misión** en el fondo: primero lo atrasado y lo de hoy, después lo más cercano.
- **Negocios**: íconos por tipo sacados de OpenStreetMap. En *Ajustes > Negocios en el mapa* se eligen los tipos.
- Lugares y misiones se guardan solo en el teléfono.

## Compilar

**Opción A: Android Studio**

1. Abrí la carpeta `MapaVivo` con *File → Open*.
2. Esperá a que Gradle sincronice. La primera vez descarga las dependencias.
3. Conectá el teléfono con la depuración USB activada y tocá *Run*.

**Opción B: GitHub, sin instalar nada**

1. Subí la carpeta a un repositorio de GitHub.
2. El workflow `.github/workflows/build.yml` compila solo.
3. Descargá el APK desde *Actions → Compilar APK → Artifacts*.

`app/debug.keystore` es una clave de prueba fija, para que cada APK se instale encima del anterior.
No sirve para publicar en Play Store.

## Usar

1. Abrí **Mapa Vivo** y elegí el estilo, el zoom y si querés la vista 3D.
2. Tocá **Permitir ubicación** y, en la segunda pantalla, elegí **Permitir todo el tiempo**.
   Sin ese permiso, Android no le da la ubicación al fondo cuando la app está cerrada.
3. Tocá **Usar como fondo** y elegí inicio, bloqueo o ambos.

## Archivos

| Archivo | Qué hace |
|---|---|
| `MapWallpaperService.kt` | El fondo de pantalla: le da la superficie a `StillMap` y avisa cuándo se ve |
| `StillMap.kt` | El motor del fondo: mapa dibujado aparte, movimiento, seguimiento y ajustes |
| `Sway.kt` | El vaivén al mover el celular |
| `Icons.kt` | Íconos en cuadraditos de negocios y lugares |
| `Compass.kt` | Hacia dónde apunta el celular |
| `MapOverlay.kt` | Tu posición y tus lugares sobre un mapa en movimiento |
| `MapRenderer.kt` | Genera la imagen del mapa con MapLibre y sirve las fuentes incluidas |
| `LocationHelper.kt` | Pide la ubicación con consumo balanceado y un límite de tiempo |
| `SettingsActivity.kt` | Pantalla principal: mapa a pantalla completa, botones y paneles |
| `Look.kt` | Aplica los retoques del usuario (y el 3D) sobre el estilo original |
| `StyleEditor.kt` | Panel para retocar colores, capas y tamaños |
| `Ui.kt` | Botones, paneles inferiores y miniaturas de los estilos |
| `Prefs.kt` | Ajustes compartidos |
| `Places.kt` | Lugares importantes: tipos, guardado y panel para crearlos |
| `Missions.kt` | Misiones: datos, orden, panel y paso de los datos viejos |
| `Player.kt` | Ficha: respeto, rangos, estadísticas, cuánto paga cada cosa y el registro de lo ganado |
| `PlayerActivity.kt` | Pantalla de la ficha |
| `Shops.kt` | Tipos de negocio, sus íconos y la capa del mapa |
| `ShopFinder.kt` | Qué negocio hay en un punto y su enlace a Google Maps |
| `OfflineMap.kt` | Mapa guardado: descarga de zonas, respuestas a MapLibre sin conexión y su panel |
| `ClockPainter.kt` | El reloj del inicio |
| `Backup.kt` | Copia de seguridad: qué se guarda y cómo se revisa al recuperarla |
| `HomeActivity.kt` | Pantalla de inicio: mapa, reloj, misión, apps al costado y lista de apps |
| `HomeSetup.kt` | Prender y apagar el inicio, y el modo seguro |
| `Apps.kt` | Apps instaladas y las elegidas para el costado |
| `AppIcons.kt` | Íconos de las apps con el estilo del mapa: un dibujo de línea por función, su silueta propia o su inicial |
| `Clocks.kt` | Miniapp de reloj: alarmas, temporizadores y cronómetro guardados, y cómo se programan en Android |
| `RingService.kt` | Hace sonar las alarmas y muestra la pantalla para apagarlas |
| `ClockActivity.kt` | Pantallas de la miniapp de reloj |
| `ClockSheet.kt` | Panel para elegir y acomodar el reloj |
| `TrainActivity.kt` | Miniapp de entrenamiento: empezar una salida, rutinas e historial |
| `RunActivity.kt` | Salida en vivo sobre el mapa y su resumen |
| `Tracker.kt` | Mide la salida; el servicio la mantiene con la pantalla apagada |
| `GymActivity.kt` | Hacer una rutina, con el descanso contado |
| `Workouts.kt` | Datos de entrenamiento, recorridos y formatos de números |
| `MiniUi.kt` | Aspecto común de las miniapps |
| `DayCycle.kt` | Paletas según la hora del día |
| `IconSheet.kt` | Panel con el estilo y los colores de todos los íconos y del botón del cajón de apps |
| `ShopSheet.kt` | Ficha de un negocio en un mapa interactivo |
| `PinPainter.kt` | Dibuja los blips y el aviso del lugar más cercano |
| `Worlds.kt` | Los 32 mundos, con sus colores |
| `assets/styles`, `assets/glyphs` | Estilos de mapa y fuentes copiados de Waypoint |

## Ideas para seguir

- Mostrar la ruta activa de Waypoint encima del mapa.
- Cambiar de mundo según la hora (por ejemplo, Night City de noche).

## Licencias

- Código y estilos de Waypoint: MIT (`licencias/WAYPOINT-MIT.txt`).
- Fuentes: OFL y Apache (`licencias/`).
- Mapas: © OpenFreeMap y © colaboradores de OpenStreetMap. El crédito aparece unos
  segundos al abrir la app y al poner el fondo, y queda fijo en Ajustes y en las imágenes guardadas,
  como permiten las [pautas de OSM](https://osmfoundation.org/wiki/Attribution). No hay que sacarlo de ahí.
- Este proyecto no tiene relación con los juegos ni con sus editoras. Si lo vas a distribuir,
  revisá los derechos de los nombres de cada mundo.
