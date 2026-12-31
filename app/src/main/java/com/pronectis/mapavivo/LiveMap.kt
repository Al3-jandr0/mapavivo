package com.pronectis.mapavivo

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import kotlin.math.abs

/**
 * El mapa en vivo: te sigue, gira con la brújula y toma al instante los cambios de los ajustes.
 * Es una vista común para poder usarla tanto en el fondo de pantalla como en una pantalla propia.
 *
 * Solo trabaja entre [start] y [stop]. Aun encendido, dibuja únicamente cuando algo se movió.
 */
class LiveMap(context: Context, private val showCredit: Boolean) :
    FrameLayout(context), SharedPreferences.OnSharedPreferenceChangeListener {

    private val prefs = Prefs(context)
    private val handler = Handler(Looper.getMainLooper())
    private val mapView: MapView
    private val marks = MapOverlay(context)
    private val card = CardView(context)
    private var map: MapLibreMap? = null
    private var running = false
    private var stopLocation: (() -> Unit)? = null

    // Dónde está la cámara y hacia dónde va: cada cuadro se acerca un poco, así nada pega saltos.
    private var lat: Double
    private var lon: Double
    private var bearing = 0f
    private var toLat: Double
    private var toLon: Double
    private var heading: Float? = null
    private var ticking = false
    private var pageOffset = 0.5f

    private val compass = Compass(context) { heading = it; wake() }

    init {
        MapRenderer.ensureInit(context)
        MissionStore.migrate(context)
        val (startLat, startLon) = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        lat = startLat; lon = startLon; toLat = startLat; toLon = startLon
        val ground = look().color(Tint.GROUND)
        setBackgroundColor(ground)
        mapView = MapView(context, MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true).foregroundLoadColor(ground).camera(camera()))
        mapView.onCreate(null)
        mapView.setMaximumFps(30)
        addView(mapView)
        addView(marks)
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        mapView.getMapAsync { m ->
            map = m
            marks.map = m
            m.uiSettings.apply {
                isLogoEnabled = false
                isAttributionEnabled = false // El crédito lo dibuja [card] en la vista previa.
                isCompassEnabled = false
                setAllGesturesEnabled(false)
            }
            m.addOnCameraMoveListener { marks.invalidate() }
            m.setStyle(MapRenderer.styleFor(context, prefs.world))
            refresh()
            wake()
        }
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
    }

    private fun look() = Look.of(context, prefs.world)

    private fun camera() = CameraPosition.Builder().target(LatLng(lat, lon)).zoom(prefs.zoom.toDouble())
        .tilt(if (prefs.tilt3d) 50.0 else 0.0).bearing(bearing.toDouble()).build()

    // --- Encendido ---

    private val sleep = Runnable { mapView.onStop() }

    fun start() {
        if (running) return
        running = true
        handler.removeCallbacks(sleep)
        mapView.onStart()
        mapView.onResume()
        compass.setPlace(toLat, toLon)
        compass.start()
        stopLocation = LocationHelper.watch(context) { location ->
            prefs.saveFix(location.latitude, location.longitude)
            toLat = location.latitude
            toLon = location.longitude
            // Un salto grande (viaje con el teléfono guardado) no se recorre: se va directo.
            if (abs(toLat - lat) > 0.02 || abs(toLon - lon) > 0.02) { lat = toLat; lon = toLon; moveCamera() }
            refresh()
            wake()
        }
        refresh()
        wake()
    }

    fun stop() {
        if (!running) return
        running = false
        compass.stop()
        stopLocation?.invoke()
        stopLocation = null
        handler.removeCallbacks(tick)
        ticking = false
        mapView.onPause()
        // Se suelta del todo recién a los 10 s: desbloquear enseguida no tiene que recargar nada.
        handler.postDelayed(sleep, 10_000)
    }

    fun destroy() {
        stop()
        handler.removeCallbacksAndMessages(null)
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        map = null
        marks.map = null
        mapView.onStop()
        mapView.onDestroy()
    }

    // --- Movimiento ---

    private fun wake() {
        if (ticking || !running || map == null) return
        ticking = true
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            ticking = false
            if (!running || map == null) return
            val target = if (prefs.rotate) heading ?: bearing else 0f
            val turn = ((target - bearing) % 360f + 540f) % 360f - 180f
            val dLat = toLat - lat
            val dLon = toLon - lon
            val turning = abs(turn) > 0.6f
            val moving = abs(dLat) > 2e-6 || abs(dLon) > 2e-6
            if (turning) bearing = (bearing + turn * 0.2f + 360f) % 360f
            if (moving) { lat += dLat * 0.12; lon += dLon * 0.12 }
            if (turning || moving) {
                moveCamera()
                ticking = true
                handler.postDelayed(this, FRAME_MS)
            }
            marks.fix = if (prefs.lastFix() != null) lat to lon else null
            // La brújula avisa 30 veces por segundo aunque el teléfono esté quieto: sin cambios, no se dibuja.
            val shown = marks.heading
            if (turning || moving || shown == null || abs(shown - (heading ?: shown)) > 1f) {
                marks.heading = heading
                marks.invalidate()
            }
        }
    }

    private fun moveCamera() { map?.moveCamera(CameraUpdateFactory.newCameraPosition(camera())) }

    // --- Pantallas de inicio: el mapa es más ancho que la pantalla y se corre al pasar de una a otra ---

    fun setPage(offset: Float) {
        pageOffset = offset
        slide()
    }

    private fun slide() {
        mapView.translationX = (0.5f - pageOffset) * (mapView.width - width)
        marks.shift = mapView.x
        marks.invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val wide = if (prefs.parallax) (MeasureSpec.getSize(widthSpec) * PARALLAX).toInt() else LayoutParams.MATCH_PARENT
        (mapView.layoutParams as LayoutParams).apply { width = wide; height = LayoutParams.MATCH_PARENT }
        super.onMeasure(widthSpec, heightSpec)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        // Centrado: lo que sobra queda repartido a los dos lados.
        val side = (mapView.measuredWidth - (r - l)) / 2
        mapView.layout(-side, 0, -side + mapView.measuredWidth, b - t)
        for (view in listOf<View>(marks, card)) view.layout(0, 0, r - l, b - t)
        slide()
    }

    // --- Ajustes ---

    private fun refresh() {
        marks.pins = Pin.of(context)
        marks.accent = look().color(Tint.ME)
        marks.invalidate()
        card.invalidate()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        when (key) {
            Prefs.KEY_WORLD, Prefs.KEY_TWEAKS_REV -> {
                handler.removeCallbacks(restyle)
                handler.postDelayed(restyle, 300)
            }
            Prefs.KEY_ZOOM, Prefs.KEY_TILT -> moveCamera()
            Prefs.KEY_ROTATE -> wake()
            Prefs.KEY_PARALLAX -> requestLayout()
            Prefs.KEY_PLACES_REV, Prefs.KEY_MISSIONS_REV, Prefs.KEY_SHOW_PLACES, Prefs.KEY_SHOW_HUD -> refresh()
        }
    }

    private val restyle = Runnable {
        setBackgroundColor(look().color(Tint.GROUND))
        map?.setStyle(MapRenderer.styleFor(context, prefs.world))
        refresh()
    }

    /** Lo que queda quieto sobre el mapa: la tarjeta de misión y, en la vista previa, el crédito. */
    private inner class CardView(context: Context) : View(context) {
        private val painter = PinPainter(resources.displayMetrics.density)

        override fun onDraw(canvas: Canvas) {
            if (prefs.showHud) {
                val here = prefs.lastFix()
                val places = PlaceStore.all(context)
                painter.drawCard(canvas, MissionStore.sorted(MissionStore.open(context), places, here), places, here, width, height)
            }
            if (showCredit) painter.drawAttribution(canvas, height)
        }
    }

    private companion object {
        const val PARALLAX = 1.35f
        const val FRAME_MS = 33L
    }
}
