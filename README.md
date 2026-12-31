# Mapa Vivo

Fondo de pantalla animado para Android que muestra tu zona con los estilos de mapa
"de videojuego" de [Waypoint](https://github.com/the-geeky-couldron/waypoint) (27 mundos)
y cuatro paletas propias inspiradas en GTA VI: *Leonida: Misiones*, *Vice: Atardecer*, *Vice: Neón* y *Leonida: Playa*.

## Cómo funciona

- No dibuja el mapa en vivo, para no gastar batería. Cuando el fondo se vuelve visible
  (al desbloquear o volver al inicio), revisa si te moviste más de 120 m o si la imagen
  tiene más tiempo que el elegido. Solo en ese caso pide la ubicación y genera un mapa nuevo con
  `MapSnapshotter` de MapLibre.
- Entre revisiones pasan al menos 2 minutos. La última imagen queda guardada, así que al reiniciar
  el teléfono el fondo aparece al instante.
- Paralaje opcional: el mapa es un 35 % más ancho que la pantalla y se desplaza al pasar de una
  pantalla de inicio a otra.
- Si no hay permiso de ubicación, usa la última zona guardada (o el Obelisco de Buenos Aires).

## Pantalla principal

El mapa ocupa toda la pantalla y es la vista previa del fondo:

- **Pellizcar** el mapa elige el zoom del fondo. **3D** lo inclina.
- **Paleta**: elegir estilo con miniaturas. **Flechas cruzadas**: estilo al azar.
- **Pin**: agregar un lugar con la mira (también manteniendo apretado el mapa).
- **Lupa** y **ubicación**: buscar una dirección o volver a donde estás.
- **Cámara**: guarda la vista como imagen (Android 10 o más nuevo).
- **Menú**: el resto de los ajustes y la lista de lugares.

## Lugares anotados

- A cada lugar le ponés nombre, tipo, prioridad y, si querés, un objetivo (por ejemplo "Comprar café").
- Cada lugar es un pin en forma de gota con el ícono de su tipo (casa, trabajo, gimnasio, comida, trámites,
  regalos, citas, destino/misión, etc.), nombre y prioridad de 1 a 3 corazones. El más cercano lleva un aro
  blanco. Los lugares fuera de la pantalla se pegan al borde, como puntos chicos señalando la dirección.
- **Tarjeta de misión** al desbloquear: muestra el objetivo del lugar más cercano, la prioridad y la distancia.
  A menos de 60 m dice "OBJETIVO CUMPLIDO". Se puede apagar en los ajustes.
- Los lugares se dibujan sobre el mapa cada vez que desbloqueás, junto con tu posición. Tus widgets de
  KWGT siguen funcionando encima del fondo, igual que con Cartogram.
- Los lugares se guardan solo en el teléfono.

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
| `MapWallpaperService.kt` | El fondo de pantalla: decide cuándo redibujar, pinta el mapa, tu posición y la atribución |
| `MapRenderer.kt` | Genera la imagen del mapa con MapLibre y sirve las fuentes incluidas |
| `LocationHelper.kt` | Pide la ubicación con consumo balanceado y un límite de tiempo |
| `SettingsActivity.kt` | Pantalla principal: mapa a pantalla completa, botones y paneles |
| `Ui.kt` | Botones, paneles inferiores y miniaturas de los estilos |
| `Prefs.kt` | Ajustes compartidos |
| `Places.kt` | Lugares anotados: tipos, guardado y panel para crearlos |
| `PinPainter.kt` | Dibuja los blips y el aviso del lugar más cercano |
| `Worlds.kt` | Los 31 mundos, con sus colores |
| `assets/styles`, `assets/glyphs` | Estilos de mapa y fuentes copiados de Waypoint |

## Ideas para seguir

- Usar `WorkManager` con geovallas para redibujar aunque no mires la pantalla.
- Mostrar la ruta activa de Waypoint encima del mapa.
- Cambiar de mundo según la hora (por ejemplo, Night City de noche).

## Licencias

- Código y estilos de Waypoint: MIT (`licencias/WAYPOINT-MIT.txt`).
- Fuentes: OFL y Apache (`licencias/`).
- Mapas: © OpenFreeMap y © colaboradores de OpenStreetMap. La atribución se dibuja en el fondo
  y no hay que sacarla.
- Este proyecto no tiene relación con los juegos ni con sus editoras. Si lo vas a distribuir,
  revisá los derechos de los nombres de cada mundo.
