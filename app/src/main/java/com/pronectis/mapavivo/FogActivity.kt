package com.pronectis.mapavivo

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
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
import java.util.concurrent.Executors
import kotlin.math.hypot

/** Marcar a mano lo que ya se conoce: se pinta con un dedo y con dos se mueve el mapa. */
class FogActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var mapView: MapView
    private lateinit var overlay: MapOverlay
    private lateinit var brush: Brush
    private lateinit var undo: View
    private lateinit var known: TextView
    private var map: MapLibreMap? = null
    private var shops: ShopView? = null
    private val before = ArrayDeque<FogGrid>()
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
        val panel = MiniUi.column(this).apply { setBackgroundColor(MiniUi.NAVY); isClickable = true }
        panel.addView(MiniUi.row(this).apply {
            addView(MiniUi.title(context, "LO QUE YA CONOZCO", 26f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            undo = MiniUi.icon(context, R.drawable.l_rotate_ccw, "Deshacer", MiniUi.PINK, ::undo)
            addView(undo, LinearLayout.LayoutParams(dp(46), dp(46)))
        })
        known = Ui.text(this, "", 14f, MiniUi.SUB)
        panel.addView(known)
        panel.addView(LinearLayout(this).apply {
            addView(Ui.chips(context, listOf("Destapar", "Tapar"), 0) { brush.covers = it == 1 })
        }, MiniUi.below(this, 12))
        panel.addView(Ui.chips(this, SIZES.map { it.first }, 1) { brush.radius = dp(SIZES[it].second).toFloat() }, MiniUi.below(this, 8))
        brush.radius = dp(SIZES[1].second).toFloat()
        panel.addView(LinearLayout(this).apply {
            fun quick(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description, run = run)
            addView(Ui.actions(context, listOf(
                quick(R.drawable.l_home, "Mi barrio", "Destapar mi barrio") { around(listOf(PlaceKind.CASA), Fog.NEAR, "Guardá primero un lugar de tipo Casa.") },
                quick(R.drawable.l_pin, "Mis lugares", "Destapar alrededor de mis lugares") { around(PlaceKind.entries, 300.0, "Todavía no guardaste lugares.") },
                quick(R.drawable.l_check, "Listo", "Listo") { finish() },
            )), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }, MiniUi.below(this, 12))
        root.addView(panel, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
        val hint = Ui.text(this, "Pintá con un dedo. Con dos, movés y acercás el mapa.", 14f).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(Skin.fade(Skin.now.pin, 0xE6), dp(20).toFloat())
            setPadding(dp(16), dp(9), dp(16), dp(9))
        }
        val head = FrameLayout(this).apply { addView(hint, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER_HORIZONTAL)) }
        root.addView(head, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))
        MiniUi.edges(this, root) { up, down ->
            head.setPadding(dp(12), dp(10) + up, dp(12), 0)
            panel.setPadding(dp(20), dp(14), dp(20), dp(16) + down)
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
        m.setMinZoomPreference(10.0)
        m.setMaxZoomPreference(18.0)
        m.addOnCameraMoveListener { overlay.invalidate() }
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
    private fun change(edit: (FogGrid) -> Unit) = worker.execute {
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

    private fun stroke(points: List<PointF>, radius: Float, covers: Boolean) {
        val projection = map?.projection ?: return
        val spots = points.map { projection.fromScreenLocation(it) }
        // El tamaño del pincel es el que se ve: de lejos pinta más.
        val edge = projection.fromScreenLocation(PointF(points[0].x + radius, points[0].y))
        val meters = spots[0].distanceTo(edge).coerceIn(MIN_METERS, MAX_METERS)
        change { grid -> spots.forEach { if (covers) grid.cover(it.latitude, it.longitude, meters) else grid.reveal(it.latitude, it.longitude, meters) } }
    }

    /** El pincel. Al apoyar un segundo dedo suelta lo que estaba pintando y le pasa los toques al mapa. */
    private inner class Brush(context: Context) : View(context) {
        var radius = 0f
        var covers = false
        private val path = Path()
        private val points = ArrayList<PointF>()
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private var moving = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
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
                stroke(points.toList(), radius, covers)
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

        override fun onDraw(canvas: Canvas) {
            if (path.isEmpty) return
            pen.strokeWidth = radius * 2
            pen.color = Skin.fade(if (covers) Skin.now.base else Skin.now.accent, 110)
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
        const val MIN_METERS = 25.0
        const val MAX_METERS = 2_500.0
    }
}
