package com.pronectis.mapavivo

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceHolder
import org.maplibre.android.snapshotter.MapSnapshotter

/**
 * Fondo de respaldo para los teléfonos donde el mapa en vivo no anda: una imagen del mapa algo más grande que la
 * pantalla, que se mece igual y se vuelve a pedir cuando te movés. Se dibuja directo sobre la superficie del fondo.
 */
class StillMap(
    private val context: Context, private val holder: SurfaceHolder,
    private val width: Int, private val height: Int, private val showCredit: Boolean,
) : SharedPreferences.OnSharedPreferenceChangeListener {
    private val prefs = Prefs(context)
    private val handler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val painter = PinPainter(context)
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val sway = Sway()
    private val compass = Compass(context) { onMove() }
    private var image: Bitmap? = null
    private var imageAt: Pair<Double, Double>? = null
    private var loading: MapSnapshotter? = null
    private var stopLocation: (() -> Unit)? = null
    private var running = false
    private var lastDraw = 0L

    init {
        MissionStore.migrate(context)
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        draw()
    }

    fun start() {
        if (running) return
        running = true
        sway.reset()
        if (prefs.motion != Motion.QUIETO) compass.start()
        stopLocation = LocationHelper.watch(context) { location ->
            prefs.saveFix(location.latitude, location.longitude)
            val moved = MissionStore.meters(imageAt, location.latitude to location.longitude)
            if (moved == null || moved > 15f) load()
        }
        load()
    }

    fun stop() {
        running = false
        compass.stop()
        stopLocation?.invoke()
        stopLocation = null
    }

    fun destroy() {
        stop()
        loading?.cancel()
        loading = null
        handler.removeCallbacksAndMessages(null)
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        image = null
    }

    private fun load() {
        if (loading != null) return
        val here = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        loading = MapRenderer.render(context, prefs.world, here.first, here.second, prefs.zoom, prefs.tilt3d,
            (width * ZOOM).toInt(), (height * ZOOM).toInt(), Pin.of(context)) { result ->
            loading = null
            if (result == null) return@render
            val whole = result.bitmap.copy(Bitmap.Config.ARGB_8888, true)
            Canvas(whole).let {
                painter.drawPins(it, result.pins, 0f, 0f, 1f, whole.width, whole.height)
                if (prefs.lastFix() != null) painter.drawMarker(it, whole.width / 2f, whole.height / 2f, look().color(Tint.ME))
            }
            image = whole
            imageAt = here
            draw()
        }
    }

    private fun look() = Look.of(context, prefs.world)

    private fun onMove() {
        val now = SystemClock.uptimeMillis()
        if (!running || now - lastDraw < 33) return
        if (sway.step(compass.heading ?: 0f, compass.roll, compass.pitch, now)) draw()
    }

    private fun draw() {
        lastDraw = SystemClock.uptimeMillis()
        val canvas = try { holder.lockHardwareCanvas() } catch (_: Exception) { null } ?: return
        try {
            canvas.drawColor(look().color(Tint.GROUND))
            image?.let {
                canvas.save()
                canvas.translate(width / 2f + sway.side * 24f * density, height / 2f + sway.lean * 24f * density)
                canvas.rotate(-sway.turn * 0.4f)
                canvas.drawBitmap(it, -it.width / 2f, -it.height / 2f, smooth)
                canvas.restore()
            }
            if (prefs.showHud) {
                val here = prefs.lastFix()
                val places = PlaceStore.all(context)
                painter.drawCard(canvas, MissionStore.sorted(MissionStore.open(context), places, here), places, here, width, height)
            }
            if (showCredit) painter.drawAttribution(canvas, height)
        } finally {
            try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) { }
        }
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        when (key) {
            Prefs.KEY_MOTION -> { sway.reset(); if (running && prefs.motion != Motion.QUIETO) compass.start() else compass.stop(); draw() }
            Prefs.KEY_SHOW_HUD -> draw()
            Prefs.KEY_WORLD, Prefs.KEY_TWEAKS_REV, Prefs.KEY_ZOOM, Prefs.KEY_TILT, Prefs.KEY_PLACES_REV, Prefs.KEY_MISSIONS_REV,
            Prefs.KEY_SHOW_PLACES -> { loading?.cancel(); loading = null; handler.removeCallbacksAndMessages(null); handler.postDelayed({ load() }, 300) }
        }
    }

    private companion object {
        /** Margen para poder correr y girar la imagen sin que se vean los bordes. */
        const val ZOOM = 1.32f
    }
}
