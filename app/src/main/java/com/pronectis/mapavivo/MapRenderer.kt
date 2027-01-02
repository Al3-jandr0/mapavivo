package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.snapshotter.MapSnapshot
import org.maplibre.android.snapshotter.MapSnapshotter
import kotlin.math.max
import kotlin.math.roundToInt

/** El mapa dibujado y dónde cayó cada lugar anotado, en píxeles de esa imagen. */
class RenderResult(val bitmap: Bitmap, val pins: List<Pin>, private val snapshot: MapSnapshot, private val scale: Float) {
    /** Dónde cae un punto del mapa en la imagen. */
    fun pixel(lat: Double, lon: Double): PointF = snapshot.pixelForLatLng(LatLng(lat, lon)).apply { set(x * scale, y * scale) }
    /**
     * Qué punto del mapa hay en un píxel de la imagen, buscándolo desde [near]. Se hace al revés que [pixel], con
     * unos pasos de Newton, porque `latLngForPixel` devuelve un punto corrido. También sirve con el mapa inclinado.
     */
    fun at(x: Float, y: Float, near: LatLng): LatLng {
        var lat = near.latitude
        var lon = near.longitude
        val step = 1e-3
        repeat(8) {
            val p = pixel(lat, lon)
            val east = pixel(lat, lon + step)
            val north = pixel(lat + step, lon)
            val a = (east.x - p.x) / step
            val b = (north.x - p.x) / step
            val c = (east.y - p.y) / step
            val d = (north.y - p.y) / step
            val det = a * d - b * c
            if (det == 0.0 || det.isNaN()) return LatLng(lat, lon)
            // Con tope, por si se toca cerca del horizonte.
            lon += (((x - p.x) * d - (y - p.y) * b) / det).coerceIn(-0.02, 0.02)
            lat += (((y - p.y) * a - (x - p.x) * c) / det).coerceIn(-0.02, 0.02)
        }
        return LatLng(lat, lon)
    }
}

/**
 * Dibuja una "foto" del mapa con MapSnapshotter: no necesita una vista en pantalla,
 * así que funciona dentro de un WallpaperService. Debe llamarse desde el hilo principal.
 */
object MapRenderer {
    private const val TAG = "MapaVivo"

    /**
     * Crédito obligatorio de los datos del mapa. Las pautas de OSM (osmfoundation.org/wiki/Attribution)
     * permiten ocultarlo tras 5 segundos o mostrarlo solo al inicio, si se puede volver a encontrar:
     * aparece al abrir la app y en la vista previa del fondo, y queda fijo en Ajustes y en las imágenes guardadas.
     */
    const val ATTRIBUTION = "OpenFreeMap © OpenMapTiles · Datos © OpenStreetMap"
    private var initialized = false

    // Tipografías propias de los estilos (vienen en assets/glyphs, adaptado de Waypoint MapGlyphs.kt).
    private val bundledFonts = setOf(
        "Waypoint Condensed", "Waypoint Technical", "Waypoint Pixel", "Waypoint Terminal",
        "Waypoint Atlas", "Waypoint Classic", "Waypoint Western",
    )

    private fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        MapLibre.getInstance(app)
        // Sin red, MapLibre ni siquiera hace los pedidos, y el mapa guardado no llegaría a responder: se le dice que siempre hay.
        MapLibre.setConnected(true)
        // Al volver la conexión hay que avisarle, para que pida ya mismo lo que le faltó.
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        app.getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                main.post { MapLibre.setConnected(false); MapLibre.setConnected(true) }
            }
        })
        HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            val parts = url.pathSegments
            val isBundledFont = url.host == "tiles.openfreemap.org" && parts.size == 3 &&
                parts[0] == "fonts" && parts[1] in bundledFonts && parts[2].matches(Regex("[0-9]+-[0-9]+\\.pbf"))
            if (!isBundledFont) return@addInterceptor OfflineMap.answer(app, chain)
            val bytes = try {
                app.assets.open("glyphs/${parts[1]}/${parts[2]}").use { it.readBytes() }
            } catch (_: java.io.IOException) { null }
            if (bytes != null) {
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Bundled font")
                    .header("Cache-Control", "public, max-age=31536000")
                    .body(bytes.toResponseBody("application/x-protobuf".toMediaType())).build()
            } else {
                // Caracteres que la fuente no cubre: se piden a OpenFreeMap con Noto Sans.
                try { chain.proceed(request.newBuilder().url(url.newBuilder().setPathSegment(1, "Noto Sans Regular").build()).build()) }
                catch (_: java.io.IOException) { OfflineMap.answer(app, chain) }
            }
        }.build())
        initialized = true
    }

    /** Debe llamarse antes de crear un MapView propio (lo usa la pantalla principal). */
    fun ensureInit(context: Context) = init(context)

    /** Texturas de relleno que usan algunos mundos, por el nombre que piden los estilos. */
    fun textures(context: Context): Map<String, Bitmap> {
        val res = context.resources
        return mapOf(
            "pixel-grass" to R.drawable.pixel_grass,
            "pixel-stone" to R.drawable.pixel_stone,
            "pixel-water" to R.drawable.pixel_water,
            "paper-fibre" to R.drawable.paper_fibre,
        ).mapValues { BitmapFactory.decodeResource(res, it.value) }
    }

    /** Estilo del mundo con sus texturas ya cargadas, para un mapa interactivo. */
    /** Mapa interactivo; mientras carga se ve del color del suelo y no en blanco. */
    fun view(context: Context, world: World) =
        MapView(context, MapLibreMapOptions.createFromAttributes(context).foregroundLoadColor(Look.of(context, world).color(Tint.GROUND)))

    fun styleFor(context: Context, world: World, near: Near? = null): Style.Builder {
        val json = Look.of(context, world).styleJson(context, near = near)
        return textures(context).entries.fold(Style.Builder().fromJson(json)) { style, (id, bitmap) -> style.withImage(id, bitmap) }
            .let { style -> (ShopGroup.images(context, world) + Transit.images(context)).entries.fold(style) { s, (id, bitmap) -> s.withImage(id, bitmap) } }
    }

    /** Ubica cada lugar en la imagen. Lo hace el propio MapLibre, así también sirve con el mapa inclinado. */
    private fun projectPins(snapshot: MapSnapshot, k: Float, pins: List<Pin>): List<Pin> {
        if (pins.isEmpty()) return emptyList()
        return try {
            pins.mapNotNull { p ->
                val pt = snapshot.pixelForLatLng(LatLng(p.lat, p.lon))
                if (pt.x.isNaN() || pt.y.isNaN()) null
                else p.copy(x = pt.x * k, y = pt.y * k)
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudieron ubicar los lugares", e)
            emptyList()
        }
    }

    /**
     * Genera un mapa de [widthPx] x [heightPx] píxeles reales centrado en (lat, lon).
     * Devuelve el snapshotter para poder cancelarlo; [done] recibe null si falló.
     */
    fun render(
        context: Context,
        world: World,
        lat: Double,
        lon: Double,
        zoom: Float,
        tilt: Double,
        bearing: Double,
        widthPx: Int,
        heightPx: Int,
        pins: List<Pin>,
        hidden: Set<String> = emptySet(),
        done: (RenderResult?) -> Unit,
    ): MapSnapshotter {
        init(context)
        val res = context.resources
        // MapSnapshotter trabaja en dp y multiplica por pixelRatio: así los textos salen del tamaño correcto.
        val ratio = res.displayMetrics.density.coerceIn(1f, 3f)
        val w = max(64, (widthPx / ratio).roundToInt())
        val h = max(64, (heightPx / ratio).roundToInt())
        val json = Look.of(context, world).styleJson(context, hidden, Near.of(context, lat, lon, zoom.toDouble()))
        val camera = CameraPosition.Builder()
            .target(LatLng(lat, lon))
            .zoom(zoom.toDouble())
            .tilt(tilt)
            .bearing(bearing)
            .build()
        val options = MapSnapshotter.Options(w, h)
            .withStyleBuilder(Style.Builder().fromJson(json))
            .withCameraPosition(camera)
            .withPixelRatio(ratio)
            .withLogo(false)
        // La librería estampa su propia atribución, que quedaba encimada con la nuestra y con la barra
        // del teléfono. Se omite acá porque quien usa la imagen siempre muestra [ATTRIBUTION] según esas pautas.
        val snapshotter = object : MapSnapshotter(context.applicationContext, options) {
            override fun addOverlay(mapSnapshot: MapSnapshot) = Unit
        }
        snapshotter.setObserver(object : MapSnapshotter.Observer {
            override fun onDidFinishLoadingStyle() = Unit
            override fun onStyleImageMissing(id: String) {
                // Texturas que algunos mundos usan como relleno (Pixel World, pergaminos, etc.).
                (ShopGroup.image(context, id, world) ?: Transit.image(context, id))?.let { snapshotter.addImage(id, it, false); return }
                val drawable = when (id) {
                    "pixel-grass" -> R.drawable.pixel_grass
                    "pixel-stone" -> R.drawable.pixel_stone
                    "pixel-water" -> R.drawable.pixel_water
                    "paper-fibre" -> R.drawable.paper_fibre
                    else -> return
                }
                snapshotter.addImage(id, BitmapFactory.decodeResource(res, drawable), false)
            }
        })
        snapshotter.start({ snapshot ->
            val bmp = snapshot.bitmap
            // El centro del mapa cae justo en el medio de la imagen: de ahí sale la escala dp -> píxeles.
            val center = snapshot.pixelForLatLng(LatLng(lat, lon))
            val k = if (center.x > 1f) bmp.width / 2f / center.x else 1f
            done(RenderResult(bmp, projectPins(snapshot, k, Pin.around(pins, lat, lon, zoom.toDouble(), h.toFloat())), snapshot, k))
        }, { error ->
            Log.w(TAG, "No se pudo dibujar el mapa (${world.file}): $error")
            done(null)
        })
        return snapshotter
    }
}
