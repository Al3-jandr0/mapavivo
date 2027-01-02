package com.pronectis.mapavivo

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.location.Geocoder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.hypot

/** Marcar a mano las secciones que ya se conocen: se tocan de a una o se pintan con el dedo, y un buscador lleva a otra ciudad. */
class FogActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var mapView: MapView
    private lateinit var overlay: MapOverlay
    private lateinit var brush: Brush
    private lateinit var undo: View
    private lateinit var known: TextView
    private lateinit var hint: TextView
    private lateinit var panel: View
    private var map: MapLibreMap? = null
    private var shops: ShopView? = null
    private val before = ArrayDeque<FogSections>()
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        if (!prefs.fog) { finish(); return }
        MapRenderer.ensureInit(this)
        mapView = MapRenderer.view(this, prefs.world)
        mapView.onCreate(savedInstanceState)
        overlay = MapOverlay(this)
        brush = Brush(this)
        val root = FrameLayout(this)
        root.setBackgroundColor(Look.of(this, prefs.world).color(Tint.GROUND))
        for (view in listOf(mapView, overlay, brush)) root.addView(view, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val column = MiniUi.column(this).apply { setBackgroundColor(MiniUi.NAVY); isClickable = true }
        column.addView(MiniUi.row(this).apply {
            addView(MiniUi.title(context, "LO QUE YA CONOZCO", 26f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.icon(context, R.drawable.l_search, "Buscar un lugar", MiniUi.PINK, ::search), LinearLayout.LayoutParams(dp(46), dp(46)))
            undo = MiniUi.icon(context, R.drawable.l_rotate_ccw, "Deshacer", MiniUi.PINK, ::undo)
            addView(undo, LinearLayout.LayoutParams(dp(46), dp(46)))
        })
        known = Ui.text(this, "", 14f, MiniUi.SUB)
        column.addView(known)
        val sizes = Ui.chips(this, SIZES.map { it.first }, 1) { brush.radius = dp(SIZES[it].second).toFloat() }
        sizes.visibility = View.GONE
        column.addView(Ui.chips(this, listOf("Mover", "Destapar", "Tapar"), 0) {
            brush.mode = it
            sizes.visibility = if (it == MOVE) View.GONE else View.VISIBLE
            hint.text = if (it == MOVE) HINT_MOVE else HINT_PAINT
        }, MiniUi.below(this, 12))
        column.addView(sizes, MiniUi.below(this, 8))
        brush.radius = dp(SIZES[1].second).toFloat()
        column.addView(LinearLayout(this).apply {
            fun quick(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description, run = run)
            addView(Ui.actions(context, listOf(
                quick(R.drawable.l_home, "Mi barrio", "Destapar mi barrio") { around(listOf(PlaceKind.CASA), Fog.NEAR, "Guardá primero un lugar de tipo Casa.") },
                quick(R.drawable.l_pin, "Mis lugares", "Destapar alrededor de mis lugares") { around(PlaceKind.entries, 300.0, "Todavía no guardaste lugares.") },
                quick(R.drawable.l_maximize, "Lo que se ve", "Destapar todo lo que se ve", ::screen),
                quick(R.drawable.l_check, "Listo", "Listo") { finish() },
            )), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }, MiniUi.below(this, 12))
        panel = column
        root.addView(column, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
        hint = Ui.text(this, HINT_MOVE, 14f).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(Skin.fade(Skin.now.pin, 0xE6), dp(20).toFloat())
            setPadding(dp(16), dp(9), dp(16), dp(9))
        }
        val head = FrameLayout(this).apply { addView(hint, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER_HORIZONTAL)) }
        root.addView(head, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))
        MiniUi.edges(this, root) { up, down ->
            head.setPadding(dp(12), dp(10) + up, dp(12), 0)
            column.setPadding(dp(20), dp(14), dp(20), dp(16) + down)
        }
        setContentView(root)
        mapView.getMapAsync(::onMapReady)
        paint()
    }

    private fun onMapReady(m: MapLibreMap) {
        map = m
        overlay.map = m
        overlay.pins = Pin.of(this)
        overlay.fix = prefs.lastFix()
        m.uiSettings.apply {
            isLogoEnabled = false
            isAttributionEnabled = false // Figura en Ajustes y al abrir la app.
            isCompassEnabled = false
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
        }
        m.setMinZoomPreference(3.0)
        m.setMaxZoomPreference(18.0)
        m.addOnCameraMoveListener { overlay.invalidate(); brush.invalidate() }
        m.addOnMapClickListener { point ->
            if (m.cameraPosition.zoom < TAP_ZOOM) m.animateCamera(CameraUpdateFactory.newLatLngZoom(point, TAP_ZOOM + 1))
            else change { it.toggle(point.latitude, point.longitude) }
            true
        }
        val (lat, lon) = PlaceStore.all(this).firstOrNull { it.kind == PlaceKind.CASA }?.let { it.lat to it.lon } ?: prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), 13.6))
        shops = ShopView(this, m)
        m.setStyle(shops!!.style(prefs.world))
    }

    private fun paint() {
        undo.alpha = if (before.isEmpty()) 0.3f else 1f
        known.text = Fog.near(this)?.let { "Conocés el ${Fog.percent(it)} de tu barrio" } ?: "Guardá un lugar de tipo Casa para medir tu barrio"
    }

    /** Hace el cambio aparte, para no trabar el dedo, y después lo muestra. */
    private fun change(edit: (FogSections) -> Unit) = worker.execute {
        val old = Fog.edit(applicationContext, edit)
        handler.post {
            before += old
            if (before.size > 20) before.removeFirst()
            shown()
        }
    }

    private fun undo() {
        val old = before.removeLastOrNull() ?: return
        worker.execute { Fog.swap(applicationContext, old); handler.post(::shown) }
    }

    private fun shown() {
        if (isDestroyed) return
        shops?.fog()
        paint()
    }

    private fun around(kinds: List<PlaceKind>, meters: Double, empty: String) {
        val places = PlaceStore.all(this).filter { it.kind in kinds }
        if (places.isEmpty()) { android.widget.Toast.makeText(this, empty, android.widget.Toast.LENGTH_LONG).show(); return }
        change { grid -> places.forEach { grid.reveal(it.lat, it.lon, meters) } }
    }

    /** De muy lejos, un trazo taparía provincias enteras sin querer. */
    private fun far(): Boolean = ((map?.cameraPosition?.zoom ?: 0.0) < PAINT_ZOOM).also { if (it) toast("Acercá un poco el mapa para marcar.") }

    private fun toast(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()

    /** Destapa lo que queda a la vista, sin contar lo que está detrás del panel. */
    private fun screen() {
        if (far()) return
        val projection = map?.projection ?: return
        val from = projection.fromScreenLocation(PointF(0f, 0f))
        val to = projection.fromScreenLocation(PointF(brush.width.toFloat(), panel.top.toFloat()))
        change { it.fill(from.latitude, from.longitude, to.latitude, to.longitude) }
    }

    private fun go(lat: Double, lon: Double) { map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), 12.8)) }

    /** Ir a otra ciudad o a un lugar guardado sin tener que arrastrar el mapa hasta ahí. */
    private fun search() = Ui.sheet(this, "Buscar un lugar", 0.7f, dim = true) { dialog, box ->
        val results = MiniUi.column(this)
        fun row(icon: Int, title: String, text: String, run: () -> Unit) = MiniUi.item(this, icon, title, text) { dialog.dismiss(); run() }
        val field = Ui.field(this, "Ciudad, barrio o dirección").apply { imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH }
        fun look() {
            val query = field.text.toString().trim()
            if (query.isEmpty()) return
            fun say(text: String) { results.removeAllViews(); results.addView(Ui.text(this, text, 14f, Ui.MUTED), MiniUi.below(this, 12)) }
            if (!Geocoder.isPresent()) { say("Este teléfono no tiene buscador de direcciones."); return }
            say("Buscando…")
            kotlin.concurrent.thread {
                @Suppress("DEPRECATION")
                val found = try { Geocoder(this, Locale.getDefault()).getFromLocationName(query, 6) } catch (_: java.io.IOException) { null } catch (_: IllegalArgumentException) { null }
                runOnUiThread {
                    if (isDestroyed || !dialog.isShowing) return@runOnUiThread
                    if (found == null) { say("No se pudo buscar. Fijate si tenés internet."); return@runOnUiThread }
                    if (found.isEmpty()) { say("No encontré ese lugar."); return@runOnUiThread }
                    (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(field.windowToken, 0)
                    results.removeAllViews()
                    found.forEach {
                        val whole = it.getAddressLine(0).orEmpty()
                        val name = it.locality ?: it.subLocality ?: it.featureName ?: query
                        results.addView(row(R.drawable.l_pin, if (whole.startsWith(name)) name else whole.substringBefore(','), whole) { go(it.latitude, it.longitude) }, MiniUi.below(this, 8))
                    }
                }
            }
        }
        field.setOnEditorActionListener { _, _, event -> if (event == null || event.action == android.view.KeyEvent.ACTION_DOWN) look(); true }
        box.addView(field, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        box.addView(Ui.wideButton(this, "Buscar", Ui.PINK, Ui.DARK, ::look), MiniUi.below(this, 10))
        // Hasta que se busque algo, lo que ya está a mano.
        prefs.lastFix()?.let { (lat, lon) -> results.addView(row(R.drawable.l_navigation, "Mi ubicación", "Donde estás ahora") { go(lat, lon) }, MiniUi.below(this, 12)) }
        PlaceStore.all(this).forEach { place -> results.addView(row(place.kind.glyph, place.name, place.kind.title) { go(place.lat, place.lon) }, MiniUi.below(this, 8)) }
        box.addView(results, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
    }.let { }

    private fun stroke(points: List<PointF>, radius: Float, covers: Boolean) {
        if (far()) return
        val projection = map?.projection ?: return
        val spots = points.map { projection.fromScreenLocation(it) }
        // El tamaño del pincel es el que se ve: de lejos pinta más.
        val edge = projection.fromScreenLocation(PointF(points[0].x + radius, points[0].y))
        val meters = spots[0].distanceTo(edge).coerceAtMost(MAX_METERS)
        change { grid -> spots.forEach { if (covers) grid.cover(it.latitude, it.longitude, meters) else grid.reveal(it.latitude, it.longitude, meters) } }
    }

    /** El pincel. Al apoyar un segundo dedo suelta lo que estaba pintando y le pasa los toques al mapa. */
    private inner class Brush(context: Context) : View(context) {
        var radius = 0f
        var mode = MOVE
        private val path = Path()
        private val points = ArrayList<PointF>()
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private var moving = false
        private val lines = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1).toFloat() }
        private val mesh = Path()

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (mode == MOVE) return false // Le llega al mapa.
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { moving = false; begin(event.x, event.y) }
                MotionEvent.ACTION_POINTER_DOWN -> if (!moving) {
                    moving = true
                    clear()
                    val first = MotionEvent.obtain(event.downTime, event.eventTime, MotionEvent.ACTION_DOWN, event.getX(0), event.getY(0), 0)
                    mapView.dispatchTouchEvent(first)
                    first.recycle()
                }
                MotionEvent.ACTION_MOVE -> if (!moving) for (i in 0 until event.historySize) add(event.getHistoricalX(i), event.getHistoricalY(i))
                MotionEvent.ACTION_CANCEL -> clear()
            }
            if (moving) mapView.dispatchTouchEvent(event)
            else if (event.actionMasked == MotionEvent.ACTION_MOVE) add(event.x, event.y)
            else if (event.actionMasked == MotionEvent.ACTION_UP && points.isNotEmpty()) {
                stroke(points.toList(), radius, mode == COVER)
                // El trazo queda a la vista hasta que el mapa muestre el cambio.
                points.clear()
                handler.postDelayed({ if (points.isEmpty()) clear() }, 250)
            }
            return true
        }

        private fun begin(x: Float, y: Float) { clear(); points += PointF(x, y); path.moveTo(x, y); path.lineTo(x + 0.1f, y); invalidate() }

        private fun add(x: Float, y: Float) {
            val last = points.lastOrNull() ?: return
            val far = hypot(x - last.x, y - last.y)
            val step = radius / 3
            if (far < step) return
            // Con un movimiento rápido los puntos llegan separados.
            val count = (far / step).toInt().coerceAtMost(200)
            for (i in 1..count) points += PointF(last.x + (x - last.x) * i / count, last.y + (y - last.y) * i / count)
            path.lineTo(x, y)
            invalidate()
        }

        private fun clear() { points.clear(); path.reset(); invalidate() }

        /** Los bordes de las secciones. El mapa va derecho y sin inclinar, así que con dos puntos alcanza para ubicar todos. */
        private fun mesh(canvas: Canvas) {
            val m = map ?: return
            if (m.cameraPosition.zoom < MESH_ZOOM) return
            val from = m.projection.fromScreenLocation(PointF(0f, 0f))
            val to = m.projection.fromScreenLocation(PointF(width.toFloat(), height.toFloat()))
            val left = FogSections.longitudeUnits(from.longitude)
            val top = FogSections.latitudeUnits(from.latitude)
            val right = FogSections.longitudeUnits(to.longitude)
            val bottom = FogSections.latitudeUnits(to.latitude)
            val sx = width / (right - left)
            val sy = height / (bottom - top)
            mesh.rewind()
            FogSections.inside(left - 2, top - 3, right + 2, bottom + 3) { q, r ->
                val x = 2 * q + (r and 1)
                fun px(dx: Int) = ((x + dx - left) * sx).toFloat()
                fun py(dy: Int) = ((3 * r + dy - top) * sy).toFloat()
                // Tres lados de cada una: los otros tres los dibujan las vecinas.
                mesh.moveTo(px(-1), py(-1)); mesh.lineTo(px(0), py(-2)); mesh.lineTo(px(1), py(-1)); mesh.lineTo(px(1), py(1))
            }
            lines.color = Skin.fade(Skin.now.accent, 0x50)
            canvas.drawPath(mesh, lines)
        }

        override fun onDraw(canvas: Canvas) {
            mesh(canvas)
            if (path.isEmpty) return
            pen.strokeWidth = radius * 2
            pen.color = Skin.fade(if (mode == COVER) Skin.now.base else Skin.now.accent, 110)
            canvas.drawPath(path, pen)
        }
    }

    override fun onStart() { super.onStart(); if (::mapView.isInitialized) mapView.onStart() }
    override fun onResume() { super.onResume(); if (::mapView.isInitialized) mapView.onResume() }
    override fun onPause() { if (::mapView.isInitialized) mapView.onPause(); super.onPause() }
    override fun onStop() { if (::mapView.isInitialized) mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); if (::mapView.isInitialized) mapView.onLowMemory() }
    override fun onDestroy() { worker.shutdown(); if (::mapView.isInitialized) mapView.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); if (::mapView.isInitialized) mapView.onSaveInstanceState(outState) }

    private companion object {
        val SIZES = listOf("Fino" to 14, "Mediano" to 30, "Grueso" to 60)
        const val MAX_METERS = 12_000.0
        const val MOVE = 0
        const val COVER = 2
        /** Desde qué acercamiento se ven las secciones, se marcan tocándolas y se pueden pintar. */
        const val MESH_ZOOM = 11.5
        const val TAP_ZOOM = 11.0
        const val PAINT_ZOOM = 8.5
        const val HINT_MOVE = "Tocá una sección para destaparla o volver a taparla."
        const val HINT_PAINT = "Pintá con un dedo. Con dos, movés y acercás el mapa."
    }
}
