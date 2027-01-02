package com.pronectis.mapavivo

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

/** La salida sobre el mapa: en vivo mientras dura, y el resumen al terminar o al abrirla del historial. */
class RunActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var mapView: MapView
    private lateinit var overlay: MapOverlay
    private lateinit var top: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var recenter: View
    private var shops: ShopView? = null
    private var map: MapLibreMap? = null
    private var route: GeoJsonSource? = null
    private var following = true
    private var loaded = false
    private var shownWorld: World? = null
    private var shownRun: Run? = null
    private val handler = Handler(Looper.getMainLooper())
    private val compass: Compass by lazy { Compass(this) { overlay.heading = heading(); overlay.invalidate() } }
    private fun heading(): Float? = compass.heading

    private lateinit var time: TextView
    private lateinit var pace: TextView
    private lateinit var paceName: TextView
    private lateinit var far: TextView
    private lateinit var missing: TextView
    private lateinit var state: TextView
    private lateinit var pauseButton: TextView
    private var bar: View? = null

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        DayCycle.apply(this)
        MapRenderer.ensureInit(this)
        mapView = MapRenderer.view(this, prefs.world)
        mapView.defaultFocusHighlightEnabled = false
        mapView.onCreate(savedInstanceState)
        val opened = SystemClock.elapsedRealtime()
        mapView.addOnDidFinishLoadingMapListener {
            if (!loaded) Log.i("MapaVivo", "salida: mapa listo en ${SystemClock.elapsedRealtime() - opened} ms")
            loaded = true
        }
        overlay = MapOverlay(this)
        val root = FrameLayout(this)
        root.setBackgroundColor(Look.of(this, prefs.world).color(Tint.GROUND))
        root.addView(mapView, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        root.addView(overlay, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        top = MiniUi.column(this)
        root.addView(top, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))
        val low = MiniUi.column(this)
        recenter = Ui.roundButton(this, R.drawable.ic_locate, "Volver a mi ubicación") { following = true; recenter.visibility = View.GONE; follow() }.apply { visibility = View.GONE }
        low.addView(recenter, LinearLayout.LayoutParams(dp(50), dp(50)).apply { gravity = Gravity.END; marginEnd = dp(16); bottomMargin = dp(14) })
        panel = MiniUi.column(this).apply { setBackgroundColor(MiniUi.NAVY); isClickable = true }
        low.addView(panel, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        root.addView(low, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
        MiniUi.edges(this, root) { up, down ->
            top.setPadding(dp(16), dp(10) + up, dp(16), 0)
            panel.setPadding(dp(20), dp(18), dp(20), dp(18) + down)
        }
        setContentView(root)
        // El mapa se acomoda a lo que queda libre entre los dos paneles.
        panel.addOnLayoutChangeListener { _, _, t, _, b, _, oldT, _, oldB -> if (b - t != oldB - oldT) handler.post { place() } }
        mapView.getMapAsync(::onMapReady)
        open(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); open(intent) }

    private fun open(intent: Intent) {
        val run = Workouts(this).run(intent.getLongExtra(EXTRA_ID, 0))
        when {
            run != null -> showSummary(run, fresh = false)
            Tracker.current(this) != null -> showLive()
            else -> finish()
        }
    }

    // --- Mapa ---

    private fun onMapReady(m: MapLibreMap) {
        map = m
        overlay.map = m
        m.uiSettings.apply {
            isLogoEnabled = false
            isAttributionEnabled = false // Figura en Ajustes y al abrir la app.
            isCompassEnabled = false
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
        }
        m.addOnCameraMoveListener { overlay.invalidate() }
        m.addOnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && shownRun == null) { following = false; recenter.visibility = View.VISIBLE }
        }
        prefs.lastFix()?.let { (lat, lon) -> m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), ZOOM)) }
        paintMap()
        place()
    }

    private fun paintMap() {
        val m = map ?: return
        shownWorld = prefs.world
        m.setStyle((shops ?: ShopView(this, m).also { shops = it }).style(prefs.world)) { style ->
            val source = GeoJsonSource(ROUTE)
            style.addSource(source)
            fun line(id: String, color: Int, width: Float) = LineLayer(id, ROUTE).withProperties(
                PropertyFactory.lineColor(color), PropertyFactory.lineWidth(width),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
            style.addLayer(line("recorrido-borde", MiniUi.NAVY, 10f))
            style.addLayer(line("recorrido-linea", MiniUi.ORANGE, 6f))
            route = source
            drawRoute()
        }
    }

    private fun parts() = shownRun?.let { Track.decode(Workouts(this).track(it.id)) } ?: Tracker.live?.parts.orEmpty()

    private fun drawRoute() {
        val lines = parts().filter { it.size > 1 }.map { part -> LineString.fromLngLats(part.map { (lat, lon) -> Point.fromLngLat(lon, lat) }) }
        route?.setGeoJson(Feature.fromGeometry(MultiLineString.fromLineStrings(lines)))
    }

    private fun place() {
        val m = map ?: return
        val run = shownRun
        if (run == null) { follow(); return }
        val points = parts().flatten().map { (lat, lon) -> LatLng(lat, lon) }
        overlay.fix = points.lastOrNull()?.let { it.latitude to it.longitude }
        overlay.invalidate()
        if (points.isEmpty()) return
        val sides = dp(44)
        val up = dp(70)
        val down = panel.height + dp(36)
        if (points.distinct().size < 2) { m.moveCamera(CameraUpdateFactory.newCameraPosition(camera(points[0], ZOOM))); return }
        val fit = m.getCameraForLatLngBounds(LatLngBounds.Builder().includes(points).build(), intArrayOf(sides, up, sides, down), 0.0, 0.0) ?: return
        m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(fit).zoom(fit.zoom.coerceAtMost(17.0)).build()))
    }

    private fun camera(at: LatLng, zoom: Double) = CameraPosition.Builder().target(at).zoom(zoom).tilt(0.0).bearing(0.0)
        .padding(0.0, top.height.toDouble(), 0.0, panel.height.toDouble()).build()

    private fun follow() {
        val (lat, lon) = prefs.lastFix() ?: return
        overlay.fix = lat to lon
        overlay.invalidate()
        shops?.fog()
        val m = map ?: return
        if (!following) return
        val update = CameraUpdateFactory.newCameraPosition(camera(LatLng(lat, lon), m.cameraPosition.zoom.coerceAtLeast(15.0)))
        // Animar mientras carga le quita fuerza a la carga: el mapa tarda mucho más en aparecer.
        if (loaded) m.animateCamera(update, 600) else m.moveCamera(update)
    }

    // --- En vivo ---

    private fun showLive() {
        val run = Tracker.current(this) ?: return
        shownRun = null
        overlay.accent = MiniUi.ORANGE
        top.removeAllViews()
        top.addView(MiniUi.column(this).apply {
            addView(View(context).apply { setBackgroundColor(MiniUi.PINK) }, LinearLayout.LayoutParams(Ui.MATCH, dp(3)))
            addView(MiniUi.row(context).apply {
                setBackgroundColor(MiniUi.NAVY)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                addView(MiniUi.square(context, run.kind.glyph, 44), LinearLayout.LayoutParams(dp(44), dp(44)))
                addView(MiniUi.column(context).apply {
                    state = MiniUi.label(context, "")
                    addView(state)
                    addView(MiniUi.title(context, if (run.goal > 0) "${run.kind.title} ${Fmt.goal(run.goal)}" else "${run.kind.title} sin meta", 25f))
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
            })
        })
        panel.removeAllViews()
        time = MiniUi.title(this, "", 76f)
        pace = MiniUi.title(this, "", 40f)
        paceName = Ui.text(this, "", 13f, MiniUi.SUB)
        panel.addView(LinearLayout(this).apply {
            gravity = Gravity.BOTTOM
            addView(MiniUi.column(context).apply { addView(time); addView(Ui.text(context, "tiempo", 13f, MiniUi.SUB)) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.column(context).apply { gravity = Gravity.END; addView(pace); addView(paceName) })
        })
        bar = null
        if (run.goal > 0) panel.addView(FrameLayout(this).apply {
            setBackgroundColor(MiniUi.FIELD)
            bar = View(context).apply { setBackgroundColor(MiniUi.ORANGE); pivotX = 0f }
            addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }, MiniUi.below(this, 16, dp(12)))
        far = MiniUi.title(this, "", 30f)
        missing = Ui.text(this, "", 15f, MiniUi.SUB)
        panel.addView(MiniUi.row(this).apply {
            addView(far, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(missing)
        }, MiniUi.below(this, 10))
        pauseButton = MiniUi.button(this, "", main = true) { Tracker.toggle(this) }
        panel.addView(LinearLayout(this).apply {
            addView(pauseButton, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.button(context, "Terminar", main = false, ::askFinish), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
        }, MiniUi.below(this, 16))
        refresh()
    }

    private val changed: () -> Unit = { if (shownRun == null) { refresh(); drawRoute(); follow() } }

    private val kg by lazy { Player(this).kg }

    private fun refresh() {
        val run = Tracker.live ?: return
        val seconds = run.seconds()
        state.show(if (run.paused) "EN PAUSA" else run.kind.doing)
        time.show(Fmt.time(seconds))
        val now = if (run.paused) null else run.paceNow()
        pace.show(now ?: Fmt.pace(seconds.toDouble(), run.meters))
        paceName.show(if (now != null) "min por km, ahora" else "min por km, promedio")
        far.show("${Fmt.km(run.meters)} km   ≈\u00a0${Kcal.run(run.kind, run.meters, seconds, kg)}\u00a0kcal")
        missing.show(when {
            run.goal == 0 -> ""
            run.meters >= run.goal -> "¡Meta cumplida!"
            else -> "faltan ${Fmt.km(run.goal - run.meters)} km"
        })
        bar?.scaleX = (run.meters / run.goal.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
        pauseButton.show(if (run.paused) "Seguir" else "Pausar")
    }

    private val tick = object : Runnable {
        override fun run() { if (shownRun == null) refresh(); handler.postDelayed(this, 500) }
    }

    private fun askFinish() = Ui.sheet(this, "¿Terminás la salida?", 0.6f, dim = true) { dialog, box ->
        fun option(label: String, color: Int, textColor: Int, action: () -> Unit) = box.addView(Ui.wideButton(this, label, color, textColor) { dialog.dismiss(); action() },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
        option("Terminar y guardar", Ui.PINK, Ui.DARK) { Tracker.finish(this, keep = true)?.let { showSummary(it, fresh = true) } }
        option("Seguir entrenando", Ui.FIELD, Color.WHITE) { }
        option("Descartar, no la guardes", Ui.FIELD, Ui.PINK) { Tracker.finish(this, keep = false); finish() }
    }

    // --- Resumen ---

    private fun showSummary(run: Run, fresh: Boolean) {
        shownRun = run
        recenter.visibility = View.GONE
        overlay.accent = MiniUi.ORANGE
        overlay.heading = null
        compass.stop()
        top.removeAllViews()
        panel.removeAllViews()
        val reached = run.goal > 0 && run.meters >= run.goal
        panel.addView(MiniUi.label(this, run.kind.title + if (run.goal > 0) ", meta ${Fmt.goal(run.goal)}" else ""))
        panel.addView(MiniUi.title(this, if (fresh && (reached || run.goal == 0)) "MISIÓN CUMPLIDA" else if (reached) "META CUMPLIDA" else if (fresh) "SALIDA TERMINADA" else "SALIDA", 38f))
        panel.addView(LinearLayout(this).apply {
            addView(MiniUi.stat(context, Fmt.km(run.meters.toDouble()), "kilómetros", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.stat(context, Fmt.time(run.seconds), "tiempo", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.stat(context, Fmt.pace(run.seconds.toDouble(), run.meters.toDouble()), "min por km", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.stat(context, "≈\u00a0${Kcal.run(run, Player(context).kg)}", "kcal", 28f))
        }, MiniUi.below(this, 14))
        if (fresh) panel.addView(MiniUi.pay(this, Player(this).ofRun(run.id), "Una salida da respeto desde 1 km."), MiniUi.below(this, 12))
        if (run.splits.isNotEmpty()) panel.addView(splits(run.splits), MiniUi.below(this, 14))
        if (fresh) panel.addView(TrainCalendar(this, Workouts(this)).week(), MiniUi.below(this, 16))
        panel.addView(LinearLayout(this).apply {
            addView(MiniUi.button(context, "Listo", main = true) { finish() }, LinearLayout.LayoutParams(0, Ui.WRAP, 2f))
            addView(MiniUi.button(context, "Borrar", main = false) { askDelete(run) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
        }, MiniUi.below(this, 18))
        drawRoute()
    }

    /** Una barra por kilómetro, más larga cuanto más lento; el mejor va en naranja. */
    private fun splits(list: List<Int>): View {
        val slow = list.max()
        val fast = list.min()
        val rows = MiniUi.column(this)
        list.forEachIndexed { i, seconds ->
            rows.addView(MiniUi.row(this).apply {
                addView(Ui.text(context, "km ${i + 1}", 14f, MiniUi.SUB), LinearLayout.LayoutParams(dp(48), Ui.WRAP))
                val share = if (slow == fast) 1f else 0.55f + 0.45f * (seconds - fast) / (slow - fast)
                addView(LinearLayout(context).apply {
                    addView(View(context).apply { setBackgroundColor(if (seconds == fast) MiniUi.ORANGE else MiniUi.LILAC) }, LinearLayout.LayoutParams(0, dp(14), share))
                    addView(View(context), LinearLayout.LayoutParams(0, dp(14), 1.0001f - share))
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(Ui.text(context, Fmt.time(seconds), 14f, bold = true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(56), Ui.WRAP))
            }, LinearLayout.LayoutParams(Ui.MATCH, dp(26)))
        }
        if (list.size <= 5) return rows
        return ScrollView(this).apply { addView(rows); layoutParams = LinearLayout.LayoutParams(Ui.MATCH, dp(135)) }
            .let { scroll -> FrameLayout(this).apply { addView(scroll, FrameLayout.LayoutParams(Ui.MATCH, dp(135))) } }
    }

    private fun askDelete(run: Run) = Ui.sheet(this, "¿Borrar esta salida?", 0.5f, dim = true) { dialog, box ->
        Player(this).ofRun(run.id)?.let {
            box.addView(Ui.text(this, "Se descuentan los ${it.respect} de respeto que te dio.", 14f, Ui.MUTED).apply { setPadding(0, 0, 0, dp(14)) })
        }
        box.addView(Ui.wideButton(this, "Borrar", Ui.PINK, Ui.DARK) { Workouts(this).removeRun(run.id); dialog.dismiss(); finish() })
        box.addView(Ui.wideButton(this, "No, dejarla", Ui.FIELD, Color.WHITE) { dialog.dismiss() }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
    }

    // --- Ciclo de vida ---

    override fun onStart() {
        super.onStart()
        mapView.onStart()
        // La salida pudo terminar desde otro lado mientras esta pantalla no se veía.
        if (shownRun == null && Tracker.current(this) == null) finish()
        DayCycle.apply(this)
        if (map != null && shownWorld != prefs.world) paintMap()
        Tracker.watch(changed)
        if (shownRun == null) { compass.start(); changed() }
        handler.post(tick)
    }

    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }

    override fun onStop() {
        handler.removeCallbacks(tick)
        compass.stop()
        Tracker.unwatch(changed)
        mapView.onStop()
        super.onStop()
    }

    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() { mapView.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); mapView.onSaveInstanceState(outState) }

    companion object {
        /** Abre una salida del historial; sin esto, la que está en curso. */
        const val EXTRA_ID = "salida"
        private const val ROUTE = "recorrido"
        private const val ZOOM = 16.0
    }
}
