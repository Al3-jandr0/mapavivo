package com.pronectis.mapavivo

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder
import org.maplibre.android.snapshotter.MapSnapshotter
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Fondo de pantalla animado: muestra tu zona con el estilo del mundo elegido.
 *
 * No dibuja el mapa en vivo (gastaría mucha batería). Cuando el fondo se vuelve visible,
 * revisa si te moviste o si la imagen está vieja; solo entonces pide una ubicación y
 * genera un mapa nuevo. El resto del tiempo muestra la última imagen, guardada en disco.
 */
class MapWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = MapEngine()

    inner class MapEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val io = Executors.newSingleThreadExecutor()
        private val prefs = Prefs(this@MapWallpaperService)
        private val density = resources.displayMetrics.density
        private val cacheFile = File(cacheDir, "wallpaper_map.png")

        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var visible = false
        private var xOffset = 0.5f

        // Lo que hay dibujado ahora mismo.
        private var bitmap: Bitmap? = null
        private var bitmapKey: String? = null
        private var bitmapLat = Double.NaN
        private var bitmapLon = Double.NaN
        private var bitmapHasFix = false
        private var pins: List<Pin> = emptyList()
        private var renderedAt = 0L

        private var snapshotter: MapSnapshotter? = null
        private var locating = false
        private var lastCheckAt = 0L
        private var settingsChanged = false

        private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val painter = PinPainter(density)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 255, 255, 255)
            textSize = 9f * density
            setShadowLayer(2f * density, 0f, 0f, Color.argb(180, 0, 0, 0))
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            prefs.sp.registerOnSharedPreferenceChangeListener(this)
            loadCachedMap()
        }

        override fun onDestroy() {
            prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
            snapshotter?.cancel()
            snapshotter = null
            handler.removeCallbacksAndMessages(null)
            io.shutdown()
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width
            surfaceHeight = height
            draw()
            refresh(force = false)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            if (isVisible) {
                draw()
                refresh(force = false)
            }
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xStep: Float, yStep: Float, xPixels: Int, yPixels: Int) {
            this.xOffset = xOffset
            if (prefs.parallax) draw()
        }

        override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
            if (key == null) return
            if (key in Prefs.DRAW_KEYS) { draw(); return }
            if (key !in Prefs.RENDER_KEYS) return
            // Se juntan varios cambios seguidos (por ejemplo, al mover el zoom) en un solo redibujado.
            settingsChanged = true
            handler.removeCallbacks(redrawAfterSettings)
            handler.postDelayed(redrawAfterSettings, 400)
        }

        private val redrawAfterSettings = Runnable {
            draw()
            if (visible || isPreview) refresh(force = true)
        }

        private fun renderKey() = "${prefs.styleKey()}|${surfaceWidth}x$surfaceHeight"

        /** Decide si hace falta un mapa nuevo y, si hace falta, lo pide. */
        private fun refresh(force: Boolean) {
            if (surfaceWidth == 0 || surfaceHeight == 0 || locating) return
            val now = System.currentTimeMillis()
            // Evita pedir la ubicación cada vez que se vuelve al inicio.
            if (!force && !settingsChanged && bitmap != null && now - lastCheckAt < MIN_CHECK_GAP_MS) return
            lastCheckAt = now
            locating = true
            LocationHelper.current(this@MapWallpaperService) { location ->
                locating = false
                onLocation(location, force)
            }
        }

        private fun onLocation(location: Location?, force: Boolean) {
            if (location != null) prefs.saveFix(location.latitude, location.longitude)
            val saved = prefs.lastFix()
            val hasFix = location != null || saved != null
            val lat = location?.latitude ?: saved?.first ?: Prefs.DEFAULT_LAT
            val lon = location?.longitude ?: saved?.second ?: Prefs.DEFAULT_LON

            val key = renderKey()
            val moved = if (bitmapLat.isNaN()) Float.MAX_VALUE else FloatArray(1).also {
                Location.distanceBetween(bitmapLat, bitmapLon, lat, lon, it)
            }[0]
            val stale = System.currentTimeMillis() - renderedAt > prefs.refreshMinutes * 60_000L
            val needed = force || settingsChanged || bitmap == null || key != bitmapKey || moved > MOVE_THRESHOLD_M || stale
            if (needed) render(lat, lon, hasFix, key)
        }

        private fun render(lat: Double, lon: Double, hasFix: Boolean, key: String) {
            snapshotter?.cancel()
            settingsChanged = false
            // Con paralaje, el mapa es más ancho que la pantalla para poder desplazarlo.
            val factor = if (prefs.parallax) PARALLAX_FACTOR else 1f
            val width = (surfaceWidth * factor).toInt()
            val places = PlaceStore.all(this@MapWallpaperService)
            snapshotter = MapRenderer.render(
                this@MapWallpaperService, prefs.world, lat, lon, prefs.zoom, prefs.tilt3d, width, surfaceHeight, places,
            ) { result ->
                snapshotter = null
                if (result != null) {
                    bitmap = result.bitmap
                    pins = result.pins
                    bitmapKey = key
                    bitmapLat = lat
                    bitmapLon = lon
                    bitmapHasFix = hasFix
                    renderedAt = System.currentTimeMillis()
                    draw()
                    saveCachedMap(result.bitmap, key, lat, lon, hasFix, result.pins)
                }
            }
        }

        private fun draw() {
            if (surfaceWidth == 0 || surfaceHeight == 0) return
            val holder = surfaceHolder
            val canvas: Canvas = (try { holder.lockCanvas() } catch (_: Exception) { null }) ?: return
            try {
                val world = prefs.world
                canvas.drawColor(world.ground)
                val bmp = bitmap
                if (bmp != null && !bmp.isRecycled) {
                    // Escala para cubrir la pantalla; el sobrante horizontal se usa para el paralaje.
                    val scale = max(surfaceHeight.toFloat() / bmp.height, surfaceWidth.toFloat() / bmp.width)
                    val drawnW = bmp.width * scale
                    val drawnH = bmp.height * scale
                    val extraX = max(0f, drawnW - surfaceWidth)
                    val left = if (prefs.parallax) -extraX * xOffset else -extraX / 2f
                    val top = (surfaceHeight - drawnH) / 2f
                    canvas.drawBitmap(bmp, null, RectF(left, top, left + drawnW, top + drawnH), bitmapPaint)
                    if (prefs.showPlaces && pins.isNotEmpty()) {
                        val near = if (bitmapHasFix) painter.nearest(pins, bitmapLat, bitmapLon) else null
                        painter.drawPins(canvas, pins, left, top, scale, surfaceWidth, surfaceHeight, near)
                    }
                    if (bitmapHasFix) drawMarker(canvas, left + drawnW / 2f, top + drawnH / 2f, world.accent)
                    if (prefs.showPlaces && prefs.showHud && bitmapHasFix && pins.isNotEmpty()) {
                        painter.drawCard(canvas, pins, bitmapLat, bitmapLon, world.accent, surfaceWidth, surfaceHeight)
                    }
                }
                // Atribución obligatoria de los datos del mapa.
                val text = "© OpenFreeMap  © OpenStreetMap"
                canvas.drawText(text, surfaceWidth - textPaint.measureText(text) - 8f * density,
                    surfaceHeight - 14f * density, textPaint)
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        /** Tu posición: halo, borde blanco y centro con el color del mundo. */
        private fun drawMarker(canvas: Canvas, cx: Float, cy: Float, accent: Int) {
            markerPaint.style = Paint.Style.FILL
            markerPaint.color = Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent))
            canvas.drawCircle(cx, cy, 22f * density, markerPaint)
            markerPaint.color = Color.WHITE
            canvas.drawCircle(cx, cy, 10f * density, markerPaint)
            markerPaint.color = accent
            canvas.drawCircle(cx, cy, 7f * density, markerPaint)
        }

        // --- Caché en disco: al reiniciar el teléfono el fondo aparece al instante. ---

        private fun saveCachedMap(bmp: Bitmap, key: String, lat: Double, lon: Double, hasFix: Boolean, pins: List<Pin>) {
            val at = renderedAt
            io.execute {
                try {
                    FileOutputStream(cacheFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    prefs.sp.edit()
                        .putString(CACHE_KEY, key)
                        .putLong(CACHE_LAT, java.lang.Double.doubleToRawLongBits(lat))
                        .putLong(CACHE_LON, java.lang.Double.doubleToRawLongBits(lon))
                        .putBoolean(CACHE_FIX, hasFix)
                        .putString(CACHE_PINS, Pin.toJson(pins))
                        .putLong(CACHE_AT, at)
                        .apply()
                } catch (e: Exception) {
                    Log.w("MapaVivo", "No se pudo guardar el mapa en caché", e)
                }
            }
        }

        private fun loadCachedMap() {
            if (!cacheFile.exists()) return
            io.execute {
                val bmp = try { BitmapFactory.decodeFile(cacheFile.path) } catch (_: Exception) { null } ?: return@execute
                val sp = prefs.sp
                handler.post {
                    if (bitmap != null) return@post // Ya llegó un mapa más nuevo.
                    bitmap = bmp
                    bitmapKey = sp.getString(CACHE_KEY, null)
                    bitmapLat = java.lang.Double.longBitsToDouble(sp.getLong(CACHE_LAT, 0))
                    bitmapLon = java.lang.Double.longBitsToDouble(sp.getLong(CACHE_LON, 0))
                    bitmapHasFix = sp.getBoolean(CACHE_FIX, false)
                    pins = Pin.fromJson(sp.getString(CACHE_PINS, null))
                    renderedAt = sp.getLong(CACHE_AT, 0)
                    draw()
                }
            }
        }
    }

    companion object {
        private const val PARALLAX_FACTOR = 1.35f
        private const val MOVE_THRESHOLD_M = 120f
        private const val MIN_CHECK_GAP_MS = 2 * 60_000L
        private const val CACHE_KEY = "cache_key"
        private const val CACHE_LAT = "cache_lat"
        private const val CACHE_LON = "cache_lon"
        private const val CACHE_FIX = "cache_fix"
        private const val CACHE_AT = "cache_at"
        private const val CACHE_PINS = "cache_pins"
    }
}
