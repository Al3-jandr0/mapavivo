package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.location.Geocoder
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.util.Locale
import kotlin.math.min

/**
 * Mapa a pantalla completa para anotar lugares: movés el mapa hasta que la mira quede sobre
 * el sitio y tocás "Guardar lugar aquí". También se puede buscar una dirección.
 */
class PlacePickerActivity : Activity() {
    private lateinit var prefs: Prefs
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var searchBox: EditText? = null

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val world = prefs.world
        MapRenderer.ensureInit(this)

        val root = FrameLayout(this).apply {
            setBackgroundColor(world.ground)
            fitsSystemWindows = true
        }
        val view = MapView(this)
        mapView = view
        view.onCreate(savedInstanceState)
        root.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // La mira del centro no intercepta toques: el mapa se sigue moviendo por debajo.
        root.addView(CrosshairView(this, world.accent), FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER))

        // Barra superior: buscar dirección.
        val search = EditText(this).apply {
            hint = "Buscar dirección o lugar"
            setSingleLine()
            setTextColor(Color.WHITE)
            setHintTextColor(Color.argb(160, 255, 255, 255))
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> runSearch(); true }
        }
        searchBox = search
        val searchButton = Button(this).apply {
            text = "Buscar"
            setOnClickListener { runSearch() }
        }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(200, 21, 23, 26))
            setPadding(dp(12), dp(4), dp(8), dp(4))
            addView(search, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(searchButton)
        }
        root.addView(topBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Barra inferior: ir a mi ubicación / guardar.
        val here = Button(this).apply {
            text = "Mi ubicación"
            setOnClickListener { goToMyLocation() }
        }
        val save = Button(this).apply {
            text = "Guardar lugar aquí"
            setOnClickListener { saveAtCenter() }
        }
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.argb(200, 21, 23, 26))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(here, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(save, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
        }
        root.addView(bottomBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        setContentView(root)

        view.getMapAsync { m ->
            map = m
            val json = assets.open("styles/${world.file}.json").bufferedReader().use { it.readText() }
            // Las texturas van con el estilo desde el principio, así no hay que esperar a que las pida.
            var style = Style.Builder().fromJson(json)
            for ((id, bitmap) in MapRenderer.textures(this)) style = style.withImage(id, bitmap)
            m.setStyle(style)
            val (lat, lon) = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
            m.moveCamera(CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(LatLng(lat, lon)).zoom(15.5).build(),
            ))
        }
    }

    private fun saveAtCenter() {
        val target = map?.cameraPosition?.target
        if (target == null) {
            Toast.makeText(this, "El mapa todavía está cargando.", Toast.LENGTH_SHORT).show()
            return
        }
        PlaceDialog.show(this, target.latitude, target.longitude) { place ->
            Toast.makeText(this, "Guardado: ${place.kind.icon} ${place.name}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun goToMyLocation() {
        if (!LocationHelper.hasPermission(this)) {
            Toast.makeText(this, "Primero permití la ubicación en la pantalla principal.", Toast.LENGTH_LONG).show()
            return
        }
        LocationHelper.current(this) { location ->
            if (location == null) {
                Toast.makeText(this, "No se pudo obtener tu ubicación.", Toast.LENGTH_SHORT).show()
            } else {
                map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 16.5))
            }
        }
    }

    private fun runSearch() {
        val query = searchBox?.text?.toString()?.trim().orEmpty()
        if (query.isEmpty()) return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(searchBox?.windowToken, 0)
        if (!Geocoder.isPresent()) {
            Toast.makeText(this, "Este teléfono no tiene buscador de direcciones.", Toast.LENGTH_LONG).show()
            return
        }
        Thread {
            @Suppress("DEPRECATION")
            val found = try {
                Geocoder(this, Locale.getDefault()).getFromLocationName(query, 1)?.firstOrNull()
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (found == null) {
                    Toast.makeText(this, "No encontré ese lugar.", Toast.LENGTH_SHORT).show()
                } else {
                    map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(found.latitude, found.longitude), 16.5))
                }
            }
        }.start()
    }

    /** Mira de color del mundo elegido: círculo con cruz. */
    private class CrosshairView(context: Context, private val color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val cx = width / 2f
            val cy = height / 2f
            val r = min(width, height) / 2f - 6f * d
            fun strokeAll(c: Int, w: Float) {
                paint.color = c
                paint.strokeWidth = w
                canvas.drawCircle(cx, cy, r, paint)
                canvas.drawLine(cx - r - 4f * d, cy, cx - r * 0.4f, cy, paint)
                canvas.drawLine(cx + r * 0.4f, cy, cx + r + 4f * d, cy, paint)
                canvas.drawLine(cx, cy - r - 4f * d, cx, cy - r * 0.4f, paint)
                canvas.drawLine(cx, cy + r * 0.4f, cx, cy + r + 4f * d, paint)
            }
            strokeAll(Color.argb(200, 0, 0, 0), 5f * d)
            strokeAll(color, 2.5f * d)
        }
    }

    // El MapView necesita que se le avise de cada paso de la vida de la pantalla.
    override fun onStart() { super.onStart(); mapView?.onStart() }
    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }
    override fun onStop() { mapView?.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView?.onLowMemory() }
    override fun onDestroy() { mapView?.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView?.onSaveInstanceState(outState)
    }
}
