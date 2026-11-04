package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.snapshotter.MapSnapshotter
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dibuja una "foto" del mapa con MapSnapshotter: no necesita una vista en pantalla,
 * así que funciona dentro de un WallpaperService. Debe llamarse desde el hilo principal.
 */
object MapRenderer {
    private const val TAG = "MapaVivo"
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
        HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            val parts = url.pathSegments
            val isBundledFont = url.host == "tiles.openfreemap.org" && parts.size == 3 &&
                parts[0] == "fonts" && parts[1] in bundledFonts && parts[2].matches(Regex("[0-9]+-[0-9]+\\.pbf"))
            if (!isBundledFont) return@addInterceptor chain.proceed(request)
            val bytes = try {
                app.assets.open("glyphs/${parts[1]}/${parts[2]}").use { it.readBytes() }
            } catch (_: java.io.IOException) { null }
            if (bytes != null) {
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Bundled font")
                    .header("Cache-Control", "public, max-age=31536000")
                    .body(bytes.toResponseBody("application/x-protobuf".toMediaType())).build()
            } else {
                // Caracteres que la fuente no cubre: se piden a OpenFreeMap con Noto Sans.
                chain.proceed(request.newBuilder().url(url.newBuilder().setPathSegment(1, "Noto Sans Regular").build()).build())
            }
        }.build())
        initialized = true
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
        tilt3d: Boolean,
        widthPx: Int,
        heightPx: Int,
        done: (Bitmap?) -> Unit,
    ): MapSnapshotter {
        init(context)
        val res = context.resources
        // MapSnapshotter trabaja en dp y multiplica por pixelRatio: así los textos salen del tamaño correcto.
        val ratio = res.displayMetrics.density.coerceIn(1f, 3f)
        val w = max(64, (widthPx / ratio).roundToInt())
        val h = max(64, (heightPx / ratio).roundToInt())
        val json = context.assets.open("styles/${world.file}.json").bufferedReader().use { it.readText() }
        val camera = CameraPosition.Builder()
            .target(LatLng(lat, lon))
            .zoom(zoom.toDouble())
            .tilt(if (tilt3d) 50.0 else 0.0)
            .bearing(0.0)
            .build()
        val options = MapSnapshotter.Options(w, h)
            .withStyleBuilder(Style.Builder().fromJson(json))
            .withCameraPosition(camera)
            .withPixelRatio(ratio)
            .withLogo(false)
        val snapshotter = MapSnapshotter(context.applicationContext, options)
        snapshotter.setObserver(object : MapSnapshotter.Observer {
            override fun onDidFinishLoadingStyle() = Unit
            override fun onStyleImageMissing(id: String) {
                // Texturas que algunos mundos usan como relleno (Pixel World, pergaminos, etc.).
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
            done(snapshot.bitmap)
        }, { error ->
            Log.w(TAG, "No se pudo dibujar el mapa (${world.file}): $error")
            done(null)
        })
        return snapshotter
    }
}
