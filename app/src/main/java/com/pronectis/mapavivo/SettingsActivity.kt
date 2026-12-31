package com.pronectis.mapavivo

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.maplibre.android.snapshotter.MapSnapshotter

/** Pantalla de configuración: elegir mundo, zoom, permisos y aplicar el fondo. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var preview: ImageView
    private lateinit var loading: ProgressBar
    private lateinit var zoomLabel: TextView
    private lateinit var locationStatus: TextView
    private lateinit var permissionButton: Button
    private lateinit var myPlacesButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private var previewSnapshotter: MapSnapshotter? = null

    private val refreshOptions = listOf(15 to "15 minutos", 30 to "30 minutos", 60 to "1 hora", 180 to "3 horas")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        prefs = Prefs(this)
        preview = findViewById(R.id.preview)
        loading = findViewById(R.id.progress)
        zoomLabel = findViewById(R.id.zoomLabel)
        locationStatus = findViewById(R.id.locationStatus)
        permissionButton = findViewById(R.id.permission)
        myPlacesButton = findViewById(R.id.myPlaces)

        // Mundo
        val worlds = World.entries
        findViewById<Spinner>(R.id.world).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, worlds.map { it.title })
            setSelection(worlds.indexOf(prefs.world))
            onItemSelectedListener = onSelect { position ->
                if (worlds[position] != prefs.world) { prefs.world = worlds[position]; schedulePreview() }
            }
        }

        // Zoom: 13.0 a 17.0 en pasos de 0.5
        findViewById<SeekBar>(R.id.zoom).apply {
            progress = ((prefs.zoom - 13f) * 2).toInt().coerceIn(0, 8)
            updateZoomLabel(prefs.zoom)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    val zoom = 13f + value / 2f
                    updateZoomLabel(zoom)
                    if (fromUser) { prefs.zoom = zoom; schedulePreview() }
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }

        findViewById<Switch>(R.id.tilt).apply {
            isChecked = prefs.tilt3d
            setOnCheckedChangeListener { _, checked -> prefs.tilt3d = checked; schedulePreview() }
        }
        findViewById<Switch>(R.id.parallax).apply {
            isChecked = prefs.parallax
            setOnCheckedChangeListener { _, checked -> prefs.parallax = checked }
        }

        findViewById<Switch>(R.id.showPlaces).apply {
            isChecked = prefs.showPlaces
            setOnCheckedChangeListener { _, checked -> prefs.showPlaces = checked; schedulePreview() }
        }
        findViewById<Switch>(R.id.showHud).apply {
            isChecked = prefs.showHud
            setOnCheckedChangeListener { _, checked -> prefs.showHud = checked }
        }
        findViewById<Button>(R.id.addPlace).setOnClickListener {
            startActivity(Intent(this, PlacePickerActivity::class.java))
        }
        findViewById<Button>(R.id.saveHere).setOnClickListener { saveCurrentLocation() }
        myPlacesButton.setOnClickListener { showMyPlaces() }

        findViewById<Spinner>(R.id.refresh).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, refreshOptions.map { it.second })
            setSelection(refreshOptions.indexOfFirst { it.first == prefs.refreshMinutes }.coerceAtLeast(0))
            onItemSelectedListener = onSelect { position -> prefs.refreshMinutes = refreshOptions[position].first }
        }

        permissionButton.setOnClickListener { requestLocation() }
        findViewById<Button>(R.id.apply).setOnClickListener { applyWallpaper() }
    }

    override fun onResume() {
        super.onResume()
        updateLocationStatus()
        updatePlacesButton()
        // Con la app abierta siempre se puede leer la ubicación: la guardamos para el fondo.
        if (LocationHelper.hasPermission(this)) {
            LocationHelper.current(this) { location ->
                if (location != null) prefs.saveFix(location.latitude, location.longitude)
                renderPreview()
            }
        } else {
            renderPreview()
        }
    }

    override fun onDestroy() {
        previewSnapshotter?.cancel()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun updateZoomLabel(zoom: Float) {
        val detail = when {
            zoom < 14f -> "ciudad"
            zoom < 15.5f -> "barrio"
            zoom < 16.5f -> "cuadras"
            else -> "calles de cerca"
        }
        zoomLabel.text = "Zoom: %.1f (%s)".format(zoom, detail)
    }

    // --- Vista previa ---

    private val previewRunnable = Runnable { renderPreview() }

    private fun schedulePreview() {
        handler.removeCallbacks(previewRunnable)
        handler.postDelayed(previewRunnable, 450)
    }

    private fun renderPreview() {
        val w = preview.width
        val h = preview.height
        if (w == 0 || h == 0) { preview.post { renderPreview() }; return }
        previewSnapshotter?.cancel()
        loading.visibility = View.VISIBLE
        val (lat, lon) = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        val places = PlaceStore.all(this)
        previewSnapshotter = MapRenderer.render(this, prefs.world, lat, lon, prefs.zoom, prefs.tilt3d, w, h, places) { result ->
            previewSnapshotter = null
            loading.visibility = View.GONE
            if (result != null) preview.setImageBitmap(withPins(result))
            else Toast.makeText(this, "No se pudo cargar el mapa. ¿Hay conexión?", Toast.LENGTH_SHORT).show()
        }
    }

    /** Copia del mapa con los lugares dibujados encima, para la vista previa. */
    private fun withPins(result: RenderResult): Bitmap {
        if (!prefs.showPlaces || result.pins.isEmpty()) return result.bitmap
        val copy = result.bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return result.bitmap
        PinPainter(resources.displayMetrics.density)
            .drawPins(Canvas(copy), result.pins, 0f, 0f, 1f, copy.width, copy.height)
        return copy
    }

    // --- Lugares ---

    private fun updatePlacesButton() {
        myPlacesButton.text = "Mis lugares (${PlaceStore.all(this).size})"
    }

    private fun saveCurrentLocation() {
        if (!LocationHelper.hasPermission(this)) {
            Toast.makeText(this, "Primero permití la ubicación.", Toast.LENGTH_LONG).show()
            return
        }
        LocationHelper.current(this) { location ->
            if (location == null) {
                Toast.makeText(this, "No se pudo obtener tu ubicación.", Toast.LENGTH_SHORT).show()
            } else {
                PlaceDialog.show(this, location.latitude, location.longitude) {
                    updatePlacesButton()
                    renderPreview()
                }
            }
        }
    }

    private fun showMyPlaces() {
        val places = PlaceStore.all(this)
        if (places.isEmpty()) {
            Toast.makeText(this, "Todavía no anotaste ningún lugar.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = places.map { place ->
            val goal = if (place.note.isNotEmpty()) " · ${place.note}" else ""
            "${place.kind.icon}  ${place.name}$goal"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Mis lugares (tocá uno para borrarlo)")
            .setItems(labels) { _, index -> confirmDelete(places[index]) }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun confirmDelete(place: Place) {
        AlertDialog.Builder(this)
            .setTitle("¿Borrar \"${place.name}\"?")
            .setPositiveButton("Borrar") { _, _ ->
                PlaceStore.remove(this, place.id)
                updatePlacesButton()
                renderPreview()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // --- Ubicación ---

    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun hasBackground() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun updateLocationStatus() {
        val (text, button) = when {
            !LocationHelper.hasPermission(this) ->
                "Ubicación: sin permiso. El fondo va a mostrar la última zona guardada." to "Permitir ubicación"
            !hasBackground() ->
                "Ubicación: solo con la app abierta. Para que el fondo te siga, elegí \"Permitir todo el tiempo\"." to "Permitir todo el tiempo"
            else -> "Ubicación: permitida todo el tiempo ✓" to null
        }
        locationStatus.text = text
        permissionButton.visibility = if (button == null) View.GONE else View.VISIBLE
        if (button != null) permissionButton.text = button
    }

    private fun requestLocation() {
        if (!LocationHelper.hasPermission(this)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQ_FOREGROUND)
        } else if (!hasBackground()) {
            // Android exige pedir la ubicación "todo el tiempo" por separado; en Android 11+ abre los ajustes.
            AlertDialog.Builder(this)
                .setTitle("Ubicación en segundo plano")
                .setMessage("El fondo de pantalla funciona aunque la app esté cerrada. Para que el mapa se actualice cuando te movés, en la siguiente pantalla elegí \"Permitir todo el tiempo\". La ubicación no sale del teléfono: solo se usa para centrar el mapa.")
                .setPositiveButton("Continuar") { _, _ ->
                    requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), REQ_BACKGROUND)
                }
                .setNegativeButton("Ahora no", null)
                .show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updateLocationStatus()
        if (requestCode == REQ_FOREGROUND && LocationHelper.hasPermission(this)) {
            LocationHelper.current(this) { location ->
                if (location != null) prefs.saveFix(location.latitude, location.longitude)
                renderPreview()
                if (!hasBackground()) requestLocation()
            }
        }
    }

    // --- Aplicar ---

    private fun applyWallpaper() {
        val component = ComponentName(this, MapWallpaperService::class.java)
        try {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component))
        } catch (_: Exception) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (_: Exception) {
                Toast.makeText(this, "Este teléfono no permite fondos animados.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun onSelect(action: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = action(position)
        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
    }

    companion object {
        private const val REQ_FOREGROUND = 1
        private const val REQ_BACKGROUND = 2
    }
}
