package com.pronectis.mapavivo

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.app.WallpaperManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.snapshotter.MapSnapshotter
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pantalla principal: el mapa ocupa todo y es a la vez la vista previa del fondo, con botones
 * flotantes encima. Los ajustes, los estilos y los lugares se abren en paneles desde abajo.
 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var mapView: MapView
    private lateinit var overlay: MapOverlay
    private lateinit var controls: FrameLayout
    private lateinit var placeBar: LinearLayout
    private lateinit var crosshair: View
    private lateinit var searchBar: LinearLayout
    private lateinit var searchBox: EditText
    private lateinit var permissionChip: TextView
    private lateinit var tiltButton: TextView
    private lateinit var tiltBar: LinearLayout
    private lateinit var tiltSlider: SeekBar
    private lateinit var credit: TextView
    private lateinit var weather: WeatherView
    private val sky = { weather.start(); overlay.invalidate() }

    private var map: MapLibreMap? = null
    private var shops: ShopView? = null
    private var transit: TransitSheet? = null
    private var photo: MapSnapshotter? = null
    private var pinching = false
    private var placing = false
    /** Qué hacer con el punto elegido con la mira. */
    private var onPicked: ((LatLng) -> Unit)? = null

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun look() = Look.of(this, prefs.world)
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && Setup.needed(this)) startActivity(Intent(this, SetupActivity::class.java))
        prefs = Prefs(this)
        MapRenderer.ensureInit(this)
        MissionStore.migrate(this)
        mapView = MapRenderer.view(this, prefs.world)
        mapView.defaultFocusHighlightEnabled = false // Si no, con un botón físico Android aclara todo el mapa.
        mapView.onCreate(savedInstanceState)
        overlay = MapOverlay(this)
        setContentView(buildScreen())
        goEdgeToEdge()
        mapView.getMapAsync(::onMapReady)
        if (intent.hasExtra(EXTRA_SPOT)) pickMissionSpot(intent.getLongExtra(EXTRA_SPOT, 0))
    }

    // --- Armado de la pantalla ---

    private fun buildScreen(): View {
        val root = FrameLayout(this)
        root.setBackgroundColor(look().color(Tint.GROUND))
        root.addView(mapView, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        weather = WeatherView(this)
        weather.after(mapView)
        root.addView(weather, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        root.addView(overlay, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        crosshair = CrosshairView(this).apply { visibility = View.GONE }
        root.addView(crosshair, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER))

        // Todo lo que se toca va en una capa que respeta la barra de estado y la de navegación.
        val safe = FrameLayout(this)
        controls = FrameLayout(this)
        buildControls(controls)
        safe.addView(controls, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        placeBar = buildPlaceBar()
        safe.addView(placeBar, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
        searchBar = buildSearchBar()
        safe.addView(searchBar, FrameLayout.LayoutParams(Ui.MATCH, dp(56), Gravity.TOP))
        safe.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                view.setPadding(dp(16) + bars.left, dp(12) + bars.top, dp(16) + bars.right, dp(12) + bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(dp(16), dp(12) + insets.systemWindowInsetTop, dp(16), dp(12) + insets.systemWindowInsetBottom)
            }
            insets
        }
        root.addView(safe, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        return root
    }

    @Suppress("DEPRECATION")
    private fun goEdgeToEdge() {
        // Sobre un mapa claro, los íconos del teléfono van oscuros para que se lean.
        val icons = if (Color.luminance(look().color(Tint.GROUND)) > 0.35f)
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or icons
    }

    private fun buildControls(parent: FrameLayout) {
        fun circle(gravity: Int) = FrameLayout.LayoutParams(dp(56), dp(56), gravity)
        parent.addView(Ui.roundButton(this, R.drawable.ic_menu, "Ajustes") { showSettings() }, circle(Gravity.TOP or Gravity.START))
        parent.addView(Ui.roundButton(this, R.drawable.ic_shuffle, "Estilo al azar") {
            setWorld(World.entries.filter { it.isGta6 && it != prefs.world }.random())
            if (!DayCycle.load(this).on) toast(prefs.world.title)
        }, circle(Gravity.TOP or Gravity.END))

        val apply = Ui.text(this, "Usar como fondo", 16f, Ui.DARK, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(22), 0, dp(22), 0)
            Skin.bind(this) { it.background = Ui.pressable(Ui.LIGHT, Ui.dp(it.context, 28).toFloat()); it.setTextColor(Ui.DARK) }
            elevation = dp(6).toFloat()
            setOnClickListener { applyWallpaper() }
        }
        parent.addView(apply, FrameLayout.LayoutParams(Ui.WRAP, dp(56), Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        permissionChip = Ui.text(this, "", 14f, Ui.DARK, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), dp(12))
            Skin.bind(this) { it.background = Ui.pressable(MiniUi.ORANGE, Ui.dp(it.context, 22).toFloat()); it.setTextColor(Ui.DARK) }
            elevation = dp(6).toFloat()
            setOnClickListener { requestLocation() }
        }
        parent.addView(permissionChip, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(70) })

        tiltButton = Ui.text(this, "3D", 17f, Ui.DARK, bold = true).apply {
            gravity = Gravity.CENTER
            elevation = dp(6).toFloat()
            contentDescription = "Inclinar el mapa"
            setOnClickListener { setTilt(!prefs.tilt3d) }
        }
        tiltBar = buildTiltBar()
        paintTiltButton()

        fun row(gap: Int, vararg views: View) = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            clipChildren = false
            clipToPadding = false
            views.forEach { view ->
                addView(view, LinearLayout.LayoutParams(dp(58), dp(58)).apply { marginStart = dp(gap); marginEnd = dp(gap) })
            }
        }
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(tiltBar, LinearLayout.LayoutParams(dp(290), dp(48)).apply { bottomMargin = dp(14); gravity = Gravity.CENTER_HORIZONTAL })
            addView(row(10,
                Ui.roundButton(this@SettingsActivity, R.drawable.ic_search, "Buscar dirección") { showSearch(true) },
                Ui.roundButton(this@SettingsActivity, R.drawable.l_bus, "Subte y colectivos") { transit?.search() }.apply { setPadding(dp(16), dp(16), dp(16), dp(16)); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER },
                tiltButton,
                Ui.roundButton(this@SettingsActivity, R.drawable.ic_locate, "Ir a mi ubicación") { goToMyLocation() },
            ))
            addView(row(10,
                Ui.roundButton(this@SettingsActivity, R.drawable.ic_palette, "Elegir estilo") { showWorlds() },
                Ui.roundButton(this@SettingsActivity, R.drawable.ic_place, "Lugares importantes") { showMyPlaces() },
                Ui.roundButton(this@SettingsActivity, R.drawable.ic_mission, "Misiones") { startActivity(MiniApp.MISIONES.intent(this@SettingsActivity)) },
                Ui.roundButton(this@SettingsActivity, R.drawable.ic_camera, "Guardar imagen") { savePhoto() },
            ), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(14) })
            credit = Ui.text(this@SettingsActivity, MapRenderer.ATTRIBUTION, 10f).apply {
                setPadding(dp(10), dp(3), dp(10), dp(3))
                background = Ui.rounded(Color.argb(150, 23, 24, 28), dp(10).toFloat())
            }
            addView(credit, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL })
        }
        parent.clipChildren = false
        parent.addView(rows, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
    }

    /** Barra que reemplaza a los botones mientras se elige dónde va un lugar nuevo. */
    private fun buildPlaceBar() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        Skin.bind(this) { it.background = Ui.rounded(Ui.SHEET, Ui.dp(it.context, 24).toFloat()) }
        elevation = dp(8).toFloat()
        setPadding(dp(18), dp(16), dp(18), dp(16))
        addView(Ui.text(context, "Mové el mapa hasta que la mira quede sobre el lugar", 15f))
        addView(LinearLayout(context).apply {
            addView(Ui.wideButton(context, "Cancelar", Ui.FIELD, Color.WHITE) { stopPlacing() }.also(Ui::quiet), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(Ui.wideButton(context, "Guardar acá", Ui.PINK, Ui.DARK) { map?.cameraPosition?.target?.let { target -> onPicked?.invoke(target) } }.also(Ui::main),
                LinearLayout.LayoutParams(0, Ui.WRAP, 1.4f).apply { marginStart = dp(10) })
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(14) })
        addView(Ui.text(context, MapRenderer.ATTRIBUTION, 10f, Ui.MUTED).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
    }

    private fun buildSearchBar() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        Skin.bind(this) { it.background = Ui.rounded(Ui.LIGHT, Ui.dp(it.context, 28).toFloat()) }
        elevation = dp(8).toFloat()
        setPadding(dp(20), 0, dp(4), 0)
        searchBox = EditText(context).apply {
            hint = "Buscar dirección o lugar"
            setSingleLine()
            background = null
            Skin.bind(this) { it.setTextColor(Ui.DARK); it.setHintTextColor(Skin.mix(Ui.DARK, Color.WHITE, 0.4f)) }
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> runSearch(); true }
        }
        addView(searchBox, LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
        addView(Ui.text(context, "✕", 18f, Ui.DARK).apply {
            gravity = Gravity.CENTER
            contentDescription = "Cerrar búsqueda"
            setOnClickListener { showSearch(false) }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
    }

    // --- Mapa ---

    private fun onMapReady(m: MapLibreMap) {
        map = m
        overlay.map = m
        m.uiSettings.apply {
            isLogoEnabled = false
            isAttributionEnabled = false // Se muestra [credit], debajo de los botones.
            isCompassEnabled = false
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
        }
        m.setMinZoomPreference(WIDE_ZOOM)
        m.setMaxZoomPreference(MAX_ZOOM)
        val (lat, lon) = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        m.moveCamera(CameraUpdateFactory.newCameraPosition(camera(LatLng(lat, lon))))
        shops = ShopView(this, m)
        m.setStyle(shops?.style(prefs.world))
        transit = TransitSheet(this, shops!!, ::refreshOverlay) {}
        shownWorld = prefs.world
        m.addOnCameraMoveListener { overlay.invalidate() }
        m.addOnCameraMoveStartedListener { reason -> pinching = reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE }
        m.addOnCameraIdleListener {
            overlay.invalidate()
            // El zoom que se elige con los dedos es el que usa el fondo, salvo que se esté ubicando un lugar.
            val zoom = m.cameraPosition.zoom.toFloat()
            if (pinching && !placing && zoom >= MIN_ZOOM && abs(zoom - prefs.zoom) > 0.05f) prefs.zoom = zoom
            pinching = false
        }
        m.addOnMapLongClickListener { point ->
            placeHere()
            m.animateCamera(CameraUpdateFactory.newLatLng(point))
            true
        }
        m.addOnMapClickListener { point ->
            val pin = if (placing) null else overlay.pinAt(point)
            if (pin != null) { PinSheet.show(this, pin, ::refreshOverlay); return@addOnMapClickListener true }
            val found = if (placing) null else transit?.station(point) ?: ShopSheet.at(this, m, point)
            found?.let { ShopSheet.show(this, it, transit, ::refreshOverlay) }
            found != null
        }
        credit.animate().alpha(0f).setStartDelay(8_000).setDuration(600)
        refreshOverlay()
        updateFix()
        openPin()
        openPanel()
    }

    /** Lo que pidió el tutorial. */
    private fun openPanel() {
        when (intent.getStringExtra(EXTRA_PANEL)) {
            PLACES -> showMyPlaces()
            LINES -> transit?.search()
            STYLES -> showWorlds()
            ICONS -> IconSheet.show(this, changed = ::onLookChanged)
            OFFLINE -> OfflineSheet.show(this)
            SOUNDS -> SoundSheet.show(this)
            FOG -> FogSheet.show(this, map, ::onLookChanged)
            WEATHER -> WeatherSheet.show(this)
            else -> return
        }
        intent.removeExtra(EXTRA_PANEL)
    }

    /** La marca que se tocó en el fondo de pantalla: se va hasta ella y se abre su ficha. */
    private fun openPin() {
        val key = intent.getStringExtra(EXTRA_PIN) ?: return
        intent.removeExtra(EXTRA_PIN)
        val pin = Pin.of(this).firstOrNull { it.key == key } ?: return
        map?.moveCamera(CameraUpdateFactory.newLatLng(LatLng(pin.lat, pin.lon)))
        PinSheet.show(this, pin, ::refreshOverlay)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (map != null) { openPin(); openPanel() }
    }

    private fun camera(target: LatLng) = CameraPosition.Builder()
        .target(target).zoom(prefs.zoom.toDouble()).tilt(prefs.tilt).bearing(prefs.bearing.toDouble()).build()

    private fun setWorld(world: World) {
        DayCycle.picked(this, world)?.let { toast("${world.title}: queda para $it") }
        prefs.world = world
        showWorld()
    }

    private var shownWorld: World? = null

    private fun showWorld() {
        val world = prefs.world
        shownWorld = world
        Skin.refresh(this)
        paintTiltButton()
        map?.setStyle(shops?.style(world))
        goEdgeToEdge()
        refreshOverlay()
    }

    private fun setTilt(on: Boolean) {
        prefs.tilt3d = on
        paintTiltButton()
        val m = map ?: return
        m.cameraPosition.target?.let { m.animateCamera(CameraUpdateFactory.newCameraPosition(camera(it))) }
    }

    /** Cuánto se inclina: aparece arriba de los botones mientras el 3D está prendido. */
    private fun buildTiltBar() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        Skin.bind(this) { it.background = Ui.rounded(Ui.DARK, Ui.dp(it.context, 24).toFloat()) }
        elevation = dp(6).toFloat()
        setPadding(dp(18), 0, dp(8), 0)
        addView(Ui.text(context, "Inclinación", 14f))
        tiltSlider = Skin.bind(SeekBar(context)) { it.skin() }.apply {
            contentDescription = "Inclinación del 3D"
            max = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private fun degrees(at: Int) = Prefs.MIN_TILT + (Prefs.MAX_TILT - Prefs.MIN_TILT) * at / 100f
                override fun onProgressChanged(bar: SeekBar, at: Int, byUser: Boolean) {
                    if (!byUser) return
                    prefs.tiltAmount = degrees(at)
                    map?.run { moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(cameraPosition).tilt(prefs.tilt).build())) }
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        addView(tiltSlider, LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
    }

    private fun paintTiltButton() {
        val on = prefs.tilt3d
        tiltButton.background = Ui.pressable(if (on) Ui.DARK else Ui.LIGHT, dp(32).toFloat())
        tiltButton.setTextColor(if (on) Color.WHITE else Ui.DARK)
        tiltButton.isSelected = on
        tiltBar.visibility = if (on) View.VISIBLE else View.GONE
        tiltSlider.progress = ((prefs.tiltAmount - Prefs.MIN_TILT) / (Prefs.MAX_TILT - Prefs.MIN_TILT) * 100).roundToInt()
    }

    private fun refreshOverlay() {
        overlay.pins = Pin.of(this)
        overlay.fix = prefs.lastFix()
        overlay.accent = look().color(Tint.ME)
        overlay.invalidate()
        shops?.fog()
    }

    /** Lee la ubicación y centra el mapa si todavía estaba en la anterior. */
    private fun updateFix(recenter: Boolean = false) {
        if (!LocationHelper.hasPermission(this)) return
        val before = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        LocationHelper.current(this) { location ->
            if (isFinishing || isDestroyed) return@current
            if (location == null) {
                if (recenter) toast("No se pudo obtener tu ubicación.")
                return@current
            }
            prefs.saveFix(location.latitude, location.longitude)
            refreshOverlay()
            val m = map ?: return@current
            val target = m.cameraPosition.target
            val untouched = target != null && abs(target.latitude - before.first) < 1e-4 && abs(target.longitude - before.second) < 1e-4
            if (recenter || (untouched && !placing)) {
                m.animateCamera(CameraUpdateFactory.newCameraPosition(camera(LatLng(location.latitude, location.longitude))))
            }
        }
    }

    private fun goToMyLocation() {
        if (LocationHelper.hasPermission(this)) updateFix(recenter = true) else requestLocation()
    }

    // --- Buscar ---

    private fun showSearch(show: Boolean) {
        searchBar.visibility = if (show) View.VISIBLE else View.GONE
        val keyboard = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (show) {
            searchBox.requestFocus()
            searchBox.post { keyboard.showSoftInput(searchBox, 0) }
        } else {
            keyboard.hideSoftInputFromWindow(searchBox.windowToken, 0)
        }
    }

    private fun runSearch() {
        val query = searchBox.text.toString().trim()
        if (query.isEmpty()) return
        // "60" o "línea 60" es un colectivo, no una dirección.
        if (Regex("((l[ií]nea|colectivo|bondi) )?[0-9]{1,3}", RegexOption.IGNORE_CASE).matches(query)) { showSearch(false); searchBox.postDelayed({ if (!isDestroyed) transit?.search(query) }, 350); return } // Con el teclado ya guardado: si no, el panel queda detrás de los botones.
        if (!Geocoder.isPresent()) { toast("Este teléfono no tiene buscador de direcciones."); return }
        thread {
            @Suppress("DEPRECATION")
            val found = try {
                Geocoder(this, Locale.getDefault()).getFromLocationName(query, 1)?.firstOrNull()
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (found == null) {
                    toast("No encontré ese lugar.")
                } else {
                    showSearch(false)
                    map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(found.latitude, found.longitude), 16.0))
                }
            }
        }
    }

    // --- Lugares ---

    /** Muestra la mira para elegir un punto del mapa. */
    private fun startPlacing(picked: (LatLng) -> Unit) { onPicked = picked; setPlacing(true) }
    private fun stopPlacing() {
        onPicked = null
        if (intent.hasExtra(EXTRA_SPOT)) finish() else setPlacing(false) // Vuelve a las misiones.
    }

    private fun setPlacing(on: Boolean) {
        placing = on
        controls.visibility = if (on) View.GONE else View.VISIBLE
        placeBar.visibility = if (on) View.VISIBLE else View.GONE
        crosshair.visibility = if (on) View.VISIBLE else View.GONE
        if (on) showSearch(false)
    }

    private fun placeHere() = startPlacing { target ->
        PlaceSheet.show(this, target.latitude, target.longitude) { place ->
            stopPlacing()
            refreshOverlay()
            toast("Guardado: ${place.name}")
        }
    }

    private fun goTo(lat: Double, lon: Double) { map?.animateCamera(CameraUpdateFactory.newLatLng(LatLng(lat, lon))) }

    /** Fila de una lista: texto tocable a la izquierda y [side] a la derecha. */
    private fun listRow(title: CharSequence, detail: String, tap: () -> Unit, side: View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(Ui.text(context, title, 16f))
            if (detail.isNotEmpty()) addView(Ui.text(context, detail, 13f, Ui.MUTED))
            setOnClickListener { tap() }
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        addView(side)
    }

    private fun sideAction(label: String, description: String, action: () -> Unit) = Ui.text(this, label, 14f, Ui.PINK, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        minWidth = dp(48)
        contentDescription = description
        setPadding(dp(12), 0, 0, 0)
        setOnClickListener { action() }
    }

    private fun showMyPlaces() {
        val places = PlaceStore.all(this)
        Ui.sheet(this, "Lugares importantes", 0.6f, dim = true) { dialog, box ->
            box.addView(Ui.wideButton(this, "Marcar en el mapa", Ui.PINK, Ui.DARK) { dialog.dismiss(); placeHere() })
            if (places.isEmpty()) {
                box.addView(Ui.text(this, "Tu casa, la de tus amigos, el trabajo. También podés mantener apretado el mapa.", 15f, Ui.MUTED)
                    .apply { setPadding(0, dp(16), 0, 0) })
            }
            places.forEach { place ->
                box.addView(listRow(Icons.label(this, place), place.kind.title, { dialog.dismiss(); goTo(place.lat, place.lon) },
                    sideAction("Borrar", "Borrar ${place.name}") { confirmDelete(place) { dialog.dismiss(); showMyPlaces() } }))
            }
        }
    }

    /** Las misiones y los contactos se abren aparte; acá solo se elige en el mapa el punto de uno. */
    private fun pickMissionSpot(id: Long) {
        ContactStore.find(this, id)?.let { contact ->
            ContactStore.home(this, contact)?.let { goTo(it.lat, it.lon) }
            startPlacing { target ->
                toast(if (ContactStore.settle(this, contact, target.latitude, target.longitude)) "Casa de ${contact.name} marcada" else "Llegaste al máximo de lugares.")
                stopPlacing()
            }
            return
        }
        if (MissionStore.byId(this, id) == null && HabitStore.byId(this, id) == null) { finish(); return }
        startPlacing { target ->
            MissionStore.byId(this, id)?.let { MissionStore.put(this, it.copy(placeId = null, lat = target.latitude, lon = target.longitude)) }
            HabitStore.byId(this, id)?.let { HabitStore.put(this, it.copy(placeId = null, lat = target.latitude, lon = target.longitude)) }
            stopPlacing()
            toast("Misión marcada en el mapa")
        }
    }

    private fun showShopGroups() = Ui.sheet(this, "Negocios en el mapa", 0.6f, dim = true) { _, box ->
        box.addView(Ui.text(this, "Salen de OpenStreetMap: si falta alguno en tu zona, es que nadie lo cargó todavía. Se ven desde el zoom de barrio.", 13f, Ui.MUTED))
        box.addView(Ui.text(this, "Hasta dónde se ven", 16f).apply { setPadding(0, dp(14), 0, dp(8)) })
        box.addView(Ui.chips(this, ShopReach.entries.map { it.title }, prefs.shopReach.ordinal) { prefs.shopReach = ShopReach.entries[it]; onLookChanged() })
        box.addView(Switch(this).skin().apply {
            text = "Mostrar los nombres"
            Ui.lead(this, text)
            textSize = 16f
            setTextColor(Color.WHITE)
            minHeight = dp(54)
            isChecked = prefs.shopNames
            setOnCheckedChangeListener { _, on -> prefs.shopNames = on; onLookChanged() }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        box.addView(Switch(this).skin().apply {
            text = "Buscar horario y teléfono"
            Ui.lead(this, text)
            textSize = 16f
            setTextColor(Color.WHITE)
            minHeight = dp(54)
            isChecked = prefs.shopInfo
            setOnCheckedChangeListener { _, on -> prefs.shopInfo = on }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        box.addView(Ui.text(this, "Al tocar un negocio, le pregunta a OpenStreetMap por ese punto. Tu ubicación no se envía.", 13f, Ui.MUTED).apply { setPadding(0, 0, 0, dp(8)) })
        box.addView(Switch(this).skin().apply {
            text = "Paradas de colectivo en el fondo"
            Ui.lead(this, text)
            textSize = 16f
            setTextColor(Color.WHITE)
            minHeight = dp(54)
            isChecked = prefs.wallBusStops
            setOnCheckedChangeListener { _, on -> prefs.wallBusStops = on }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        box.addView(Ui.text(this, "Apagado, las paradas se siguen viendo acá en la app.", 13f, Ui.MUTED).apply { setPadding(0, 0, 0, dp(8)) })
        ShopGroup.entries.forEach { group ->
            box.addView(Switch(this).skin().apply {
                text = Icons.label(context, Icons(context).shop(group.kinds.first(), 28f, prefs.world), group.title)
                Ui.lead(this, text)
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = dp(50)
                isChecked = group in prefs.shopGroups()
                setOnCheckedChangeListener { _, on -> prefs.showShops(group, on); onLookChanged() }
            }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
    }

    private fun confirmDelete(place: Place, done: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle("¿Borrar \"${place.name}\"?")
            .setPositiveButton("Borrar") { _, _ ->
                PlaceStore.drop(this, place)
                refreshOverlay()
                done()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // --- Estilos ---

    private fun showWorlds() {
        Ui.sheet(this, "Elegí un estilo", 0.42f, dim = false) { dialog, box ->
            box.addView(Ui.wideButton(this, "Personalizar este estilo", Ui.PINK, Ui.DARK) {
                dialog.dismiss()
                StyleEditor(this, prefs, ::onLookChanged, ::setTilt).show()
            }.also(Ui::main), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            box.addView(Ui.wideButton(this, "Cambiar según la hora", Ui.FIELD, Color.WHITE) { dialog.dismiss(); DayCycleSheet.show(this, ::showWorld) }.also(Ui::quiet),
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
            val thumbs = mutableListOf<Pair<World, WorldThumb>>()
            fun section(title: String, worlds: List<World>) {
              box.addView(Ui.text(this, title, 13f, Ui.MUTED).apply { setPadding(0, dp(14), 0, dp(8)) })
              worlds.chunked(3).forEach { group ->
                val row = LinearLayout(this)
                group.forEach { world ->
                    val thumb = WorldThumb(this, world).apply { chosen = world == prefs.world }
                    thumbs += world to thumb
                    row.addView(LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(4), 0, dp(4), dp(12))
                        contentDescription = world.title
                        addView(thumb, LinearLayout.LayoutParams(Ui.MATCH, dp(84)))
                        addView(Ui.text(context, world.title, 11f).apply {
                            gravity = Gravity.CENTER
                            maxLines = 2
                            setPadding(0, dp(4), 0, 0)
                        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
                        setOnClickListener {
                            setWorld(world)
                            thumbs.forEach { (w, t) -> t.chosen = w == world }
                        }
                    }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                }
                repeat(3 - group.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
                box.addView(row)
              }
            }
            section("Inspirados en GTA 6", World.entries.filter { it.isGta6 })
            section("Otros juegos", World.entries.filter { !it.isGta6 })
        }
    }

    /** El editor cambió algo: se vuelve a cargar el estilo en el mapa. */
    private fun onLookChanged() = setWorld(prefs.world)

    // --- Ajustes ---

    /** Arriba el tutorial y debajo una sección por tema: cada cosa está en una sola. */
    private fun showSettings() {
        Ui.sheet(this, "Ajustes", 0.7f, dim = true) { dialog, box ->
            fun action(icon: Int, label: String, run: () -> Unit) = Ui.Action(icon, label) { dialog.dismiss(); run() }
            box.addView(Ui.wideButton(this, "Tutorial", Ui.PINK, Ui.DARK) { dialog.dismiss(); startActivity(Intent(this, GuideActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { bottomMargin = dp(12) })
            tiles(box, listOf(
                action(R.drawable.l_map, "Mapa", ::showMapSection),
                action(R.drawable.l_grid, "Dock", ::showDockSection),
                action(R.drawable.l_clock, "Reloj", ::showClock),
                action(R.drawable.l_user, "Perfil", ::showProfileSection),
                action(R.drawable.l_flag, "Misiones", ::showMissionsSection),
                action(R.drawable.l_wrench, "Avanzada", ::showAdvancedSection),
            ))
        }
    }

    private fun tiles(box: LinearLayout, list: List<Ui.Action>) = list.chunked(3).forEach { part ->
        box.addView(Ui.actions(this, part).apply {
            // Con menos de tres en el renglón, los botones quedan del mismo tamaño que los de arriba.
            if (list.size > 3) repeat(3 - part.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(8) }) }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { bottomMargin = dp(8) })
    }

    /** Una sección, con la flecha para volver a las demás. */
    private fun section(title: String, fill: (Dialog, LinearLayout) -> Unit) {
        var back = {}
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.l_left)
                setColorFilter(Color.WHITE)
                contentDescription = "Volver a Ajustes"
                background = Ui.pressable(Ui.FIELD, dp(20).toFloat())
                setOnClickListener { back() }
            }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
            addView(Ui.iconText(context, title, 20f, bold = true))
        }
        val dialog = Ui.sheet(this, title, 0.7f, dim = true, head = head, fill = fill)
        back = { dialog.dismiss(); showSettings() }
    }

    private fun LinearLayout.toggle(label: String, value: Boolean, change: (Boolean) -> Unit) = addView(Switch(context).skin().apply {
        text = label
        Ui.lead(this, text)
        textSize = 16f
        setTextColor(Color.WHITE)
        minHeight = dp(54)
        isChecked = value
        setOnCheckedChangeListener { _, checked -> change(checked) }
    }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))

    private fun showMapSection() = section("Mapa") { dialog, box ->
        fun action(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
        tiles(box, listOf(
            action(R.drawable.l_palette, "Estilo", "Elegir estilo", ::showWorlds),
            action(R.drawable.l_store, "Negocios", "Negocios en el mapa", ::showShopGroups),
            action(R.drawable.l_bus, "Líneas", "Líneas de colectivo y subte") { transit?.search() },
            action(R.drawable.l_cloud_rain, "Clima", "Clima") { WeatherSheet.show(this) },
            action(R.drawable.l_cloud, "Niebla", "Niebla de guerra") { FogSheet.show(this, map, ::onLookChanged) },
            action(R.drawable.l_download, "Sin internet", "Mapa sin internet") { OfflineSheet.show(this) },
        ))
        box.toggle("Mostrar lugares y misiones", prefs.showPlaces) { prefs.showPlaces = it; refreshOverlay() }
        box.toggle("Mover el mapa al cambiar de pantalla", prefs.parallax) { prefs.parallax = it }
        box.addView(Ui.iconText(this, "Movimiento del fondo al mover el celular", 16f).apply { setPadding(0, dp(12), 0, dp(8)) })
        box.addView(Ui.chips(this, Motion.entries.map { it.title }, prefs.motion.ordinal) { prefs.motion = Motion.entries[it] })
    }

    private fun showDockSection() = section("Dock") { dialog, box ->
        fun action(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
        tiles(box, listOf(
            action(R.drawable.l_move, "Orden", "Orden y tamaño de las apps") { HomeActivity.open(this, order = true) },
            action(R.drawable.l_palette, "Íconos", "Íconos de las apps") { IconSheet.show(this, changed = ::onLookChanged) },
            action(R.drawable.l_home, "Inicio", "Pantalla de inicio", ::showHomeSetup),
        ))
    }

    private fun showProfileSection() = section("Perfil") { dialog, box ->
        tiles(box, listOf(
            Ui.Action(R.drawable.l_user, "Mi perfil") { dialog.dismiss(); startActivity(MiniApp.FICHA.intent(this)) },
            Ui.Action(R.drawable.l_run, "Entrenar") { dialog.dismiss(); startActivity(MiniApp.ENTRENAR.intent(this)) },
        ))
    }

    private fun showMissionsSection() = section("Misiones") { dialog, box ->
        box.addView(Ui.wideButton(this, "Abrir Misiones", Ui.FIELD, Color.WHITE) { dialog.dismiss(); startActivity(MiniApp.MISIONES.intent(this)) }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { bottomMargin = dp(8) })
        box.toggle("Tarjeta con la próxima misión", prefs.showHud) { prefs.showHud = it }
    }

    private fun showAdvancedSection() = section("Avanzada") { dialog, box ->
        fun action(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
        tiles(box, listOf(
            action(R.drawable.l_volume_2, "Sonidos", "Sonidos") { SoundSheet.show(this) },
            action(R.drawable.l_save, "Copia", "Copia de seguridad", ::showBackup),
            action(R.drawable.l_info, "Diagnóstico", "Diagnóstico del fondo", ::showReport),
        ))
        val status = when {
            !LocationHelper.hasPermission(this) -> "Ubicación: sin permiso. El fondo muestra la última zona guardada."
            !hasBackground() -> "Ubicación: solo con la app abierta."
            else -> "Ubicación: permitida todo el tiempo ✓"
        }
        box.addView(Ui.text(this, status, 13f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
        box.addView(Ui.text(this,
            "${MapRenderer.ATTRIBUTION}. ${TransitSheet.CREDIT}. Estilos de Waypoint (MIT) y propios. Íconos: Material Design Icons y Material Symbols (Apache 2.0), Lucide (ISC), Phosphor y Pixelarticons (MIT), Temaki y Maki (CC0), y Game-icons.net, de Lorc, Delapouite y otros (CC BY 3.0). Letra del reloj: Barlow Condensed (OFL). Sin relación con los juegos ni sus editoras.",
            11f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
    }

    /** Prender o apagar Mapa Vivo como pantalla de inicio. Hasta que se prende, Android ni la ofrece. */
    private fun showHomeSetup() = Ui.sheet(this, "Pantalla de inicio", 0.7f, dim = true) { dialog, box ->
        val chosen = HomeSetup.isDefault(this)
        box.addView(Ui.text(this, if (chosen) "Mapa Vivo es tu inicio. Tu inicio de antes sigue instalado y podés volver cuando quieras."
            else "Tu inicio pasa a ser el mapa: lo movés con el dedo, tocás los negocios y tenés tus apps al costado. Tu inicio de ahora no se borra.", 15f, Ui.MUTED))
        fun option(label: String, color: Int, textColor: Int, action: () -> Unit) =
            box.addView(Ui.wideButton(this, label, color, textColor) { dialog.dismiss(); action() },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(12) })
        if (chosen) {
            option("Volver a mi inicio de antes", Ui.PINK, Ui.DARK) { HomeSetup.leave(this) }
        } else {
            option("Verlo sin cambiar nada", Ui.PINK, Ui.DARK) { HomeActivity.open(this) }
            option("Usarlo como mi inicio", Ui.FIELD, Color.WHITE) {
                HomeSetup.enable(this)
                if (!HomeSetup.request(this, REQ_HOME)) toast("Elegilo en Ajustes del teléfono > Apps predeterminadas > Inicio.")
            }
        }
    }

    /** Los botones se esconden y el reloj se ve sobre el mapa mientras se lo ajusta. */
    private fun showClock() {
        controls.visibility = View.GONE
        overlay.clockLook = look()
        overlay.invalidate()
        ClockSheet.show(this, switch = true) { overlay.invalidate() }.setOnDismissListener {
            overlay.clockLook = null
            overlay.invalidate()
            controls.visibility = View.VISIBLE
        }
    }

    // --- Copia de seguridad ---

    private fun showBackup() = Ui.sheet(this, "Copia de seguridad", 0.6f, dim = true) { dialog, box ->
        box.addView(Ui.text(this, "Guarda en un archivo tus lugares, misiones, notas, contactos, entrenamientos, perfil, zonas destapadas, estilos retocados y ajustes. Sirve para reinstalar la app o pasar a otro teléfono. El archivo tiene tus direcciones, tus contactos y tu fecha de nacimiento: guardalo en un lugar tuyo.", 15f, Ui.MUTED))
        box.addView(Ui.wideButton(this, "Guardar una copia", Ui.PINK, Ui.DARK) {
            dialog.dismiss()
            openFile(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, Backup.fileName()), REQ_EXPORT)
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16) })
        box.addView(Ui.wideButton(this, "Recuperar una copia", Ui.FIELD, Color.WHITE) {
            dialog.dismiss()
            // Algunos administradores de archivos no reconocen el tipo JSON: se deja elegir cualquiera y se revisa después.
            openFile(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), REQ_IMPORT)
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(12) })
    }

    private fun openFile(intent: Intent, request: Int) {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), request)
        } catch (_: Exception) {
            toast("Este teléfono no tiene un selector de archivos.")
        }
    }

    private fun exportTo(uri: Uri) = thread {
        val ok = try {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Backup.export(this).toByteArray()) }
            true
        } catch (_: Exception) { false }
        runOnUiThread { toast(if (ok) "Copia guardada" else "No se pudo guardar la copia.") }
    }

    private fun importFrom(uri: Uri) = thread {
        val backup = try {
            contentResolver.openInputStream(uri)!!.use { input ->
                val bytes = input.readNBytesUpTo(Backup.MAX_BYTES + 1)
                if (bytes.size > Backup.MAX_BYTES) null else Backup.read(String(bytes))
            }
        } catch (_: Exception) { null }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (backup == null) { toast("Ese archivo no es una copia de Mapa Vivo."); return@runOnUiThread }
            AlertDialog.Builder(this)
                .setTitle("¿Recuperar esta copia?")
                .setMessage("Es del ${backup.date}. Lugares: ${backup.places}. Misiones: ${backup.missions}.\n\nReemplaza lo que tenés ahora en la app: ${PlaceStore.all(this).size} lugares y ${MissionStore.all(this).size} misiones.")
                .setPositiveButton("Recuperar") { _, _ ->
                    backup.restore(this)
                    setWorld(prefs.world)
                    setTilt(prefs.tilt3d)
                    toast("Copia recuperada")
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun showReport() {
        val report = Diagnosis.report(this)
        Ui.sheet(this, "Diagnóstico del fondo", 0.7f, dim = true) { _, box ->
            box.addView(Ui.wideButton(this, "Copiar", Ui.PINK, Ui.DARK) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Mapa Vivo", report))
                toast("Copiado")
            })
            box.addView(Ui.text(this, report, 12f, Ui.MUTED).apply { setPadding(0, dp(16), 0, 0); setTextIsSelectable(true) })
        }
    }

    // --- Imagen ---

    private fun savePhoto() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { toast("Guardar la imagen necesita Android 10 o más nuevo."); return }
        val m = map ?: return
        val target = m.cameraPosition.target ?: return
        if (photo != null) return
        toast("Preparando la imagen…")
        photo = MapRenderer.render(
            this, prefs.world, target.latitude, target.longitude, m.cameraPosition.zoom.toFloat(),
            prefs.tilt, m.cameraPosition.bearing, mapView.width, mapView.height, Pin.of(this),
        ) { result ->
            photo = null
            if (result == null) { toast("No se pudo cargar el mapa. ¿Hay conexión?"); return@render }
            val image = result.bitmap.copy(Bitmap.Config.ARGB_8888, true)
            PinPainter(this).apply {
                val canvas = Canvas(image)
                drawPins(canvas, result.pins, 0f, 0f, 1f, image.width, image.height)
                drawAttribution(canvas, image.height)
            }
            thread {
                val ok = writeToGallery(image)
                runOnUiThread { toast(if (ok) "Guardada en Imágenes › Mapa Vivo" else "No se pudo guardar la imagen.") }
            }
        }
    }

    private fun writeToGallery(image: Bitmap): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "mapa-vivo-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Mapa Vivo")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            contentResolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
        } catch (_: Exception) {
            false
        }
    }

    // --- Ubicación ---

    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun hasBackground() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun updatePermissionChip() {
        val label = when {
            !LocationHelper.hasPermission(this) -> "Permitir ubicación"
            // Solo la necesita el fondo: la pantalla de inicio anda con la común.
            !hasBackground() && WallLog.isSet(this) -> "Permitir ubicación todo el tiempo"
            else -> null
        }
        permissionChip.visibility = if (label == null) View.GONE else View.VISIBLE
        permissionChip.text = label
    }

    private fun requestLocation() {
        if (!LocationHelper.hasPermission(this)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQ_FOREGROUND)
        } else if (!hasBackground()) {
            // Android exige pedir la ubicación "todo el tiempo" por separado; en Android 11+ abre los ajustes.
            AlertDialog.Builder(this)
                .setTitle("Ubicación en segundo plano")
                .setMessage("El fondo de pantalla funciona aunque la app esté cerrada. Para que el mapa se actualice cuando te movés, en la siguiente pantalla elegí \"Permitir todo el tiempo\". La ubicación se usa solo para centrar el mapa.")
                .setPositiveButton("Continuar") { _, _ ->
                    requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), REQ_BACKGROUND)
                }
                .setNegativeButton("Ahora no", null)
                .show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updatePermissionChip()
        if (requestCode == REQ_FOREGROUND && LocationHelper.hasPermission(this)) {
            updateFix(recenter = true)
            if (!hasBackground() && WallLog.isSet(this)) requestLocation()
        }
    }

    // --- Aplicar ---

    private fun applyWallpaper() {
        // Con el fondo ya puesto, volver a elegirlo no cambia nada a la vista y parece que el botón no anda.
        if (WallLog.isSet(this)) {
            WallLog.add(this, "app: ya estaba puesto")
            Ui.sheet(this, "Mapa Vivo ya es tu fondo", 0.7f, dim = true) { dialog, box ->
                box.addView(Ui.text(this, "Los cambios de estilo, lugares y misiones se ven solos en la pantalla de inicio.", 15f, Ui.MUTED))
                box.addView(Ui.wideButton(this, "Ir a la pantalla de inicio", Ui.PINK, Ui.DARK) {
                    dialog.dismiss()
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16) })
                box.addView(Ui.wideButton(this, "Elegirlo otra vez (inicio o bloqueo)", Ui.FIELD, Color.WHITE) { dialog.dismiss(); chooseWallpaper() },
                    LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(12) })
                box.addView(Ui.wideButton(this, "No lo veo en el inicio", Ui.FIELD, Color.WHITE) { dialog.dismiss(); showOtherWays("Probá de otra forma") },
                    LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(12) })
            }
            return
        }
        chooseWallpaper()
    }

    private fun chooseWallpaper() {
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, MapWallpaperService::class.java))
        if (!openPicker(intent)) showOtherWays()
    }

    /** Abre una pantalla del sistema para elegir el fondo; al volver se revisa si quedó puesto. */
    private fun openPicker(intent: Intent): Boolean = try {
        val screen = intent.resolveActivity(packageManager)?.flattenToShortString()
        WallLog.add(this, "app: abro ${intent.action?.substringAfterLast('.')} → ${screen ?: "sin resolver"}")
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_WALLPAPER)
        true
    } catch (e: Exception) {
        WallLog.add(this, "app: no abrió, $e")
        false
    }

    @Deprecated("La versión nueva exige AndroidX.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        when (requestCode) {
            REQ_EXPORT -> if (resultCode == RESULT_OK && uri != null) exportTo(uri)
            REQ_IMPORT -> if (resultCode == RESULT_OK && uri != null) importFrom(uri)
        }
        if (requestCode != REQ_WALLPAPER) return
        checkSet(resultCode, tries = if (resultCode == RESULT_OK) 8 else 2)
    }

    /** El sistema tarda en registrar el cambio, sobre todo la primera vez: se insiste antes de decir que falló. */
    private fun checkSet(resultCode: Int, tries: Int) {
        window.decorView.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val set = WallLog.isSet(this)
            if (!set && tries > 1) { checkSet(resultCode, tries - 1); return@postDelayed }
            WallLog.add(this, "app: volvió con $resultCode, puesto=$set")
            updatePermissionChip()
            if (set) toast("Mapa Vivo es tu fondo") else showOtherWays()
        }, 800)
    }

    private fun showOtherWays(title: String = "El fondo no quedó puesto") = Ui.sheet(this, title, 0.7f, dim = true) { dialog, box ->
        box.addView(Ui.text(this, "Probá elegir Mapa Vivo desde otra pantalla del teléfono, en la parte de fondos en vivo o animados.", 15f, Ui.MUTED))
        fun option(label: String, color: Int, textColor: Int, action: () -> Unit) =
            box.addView(Ui.wideButton(this, label, color, textColor) { dialog.dismiss(); action() },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(12) })
        option("Ver la lista de fondos en vivo", Ui.PINK, Ui.DARK) {
            if (!openPicker(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))) toast("Este teléfono no tiene esa pantalla.")
        }
        option("Abrir los fondos del teléfono", Ui.FIELD, Color.WHITE) {
            if (!openPicker(Intent(Intent.ACTION_SET_WALLPAPER))) toast("Este teléfono no tiene esa pantalla.")
        }
        option("Intentar de nuevo", Ui.FIELD, Color.WHITE) { chooseWallpaper() }
        option("Ver el diagnóstico", Ui.FIELD, Color.WHITE) { showReport() }
    }

    // --- Ciclo de vida (el MapView necesita que se le avise de cada paso) ---

    @Deprecated("La versión nueva exige AndroidX; esta alcanza para cerrar la búsqueda o la mira.")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            searchBar.visibility == View.VISIBLE -> showSearch(false)
            placing -> stopPlacing()
            else -> super.onBackPressed()
        }
    }

    override fun onStart() {
        super.onStart()
        mapView.onStart()
        weather.start()
        Weather.watch(sky)
        Weather.refresh(this)
        DayCycle.apply(this)
        // También pudo cambiarla el inicio o el fondo mientras esta pantalla no se veía.
        if (map != null && shownWorld != prefs.world) showWorld()
    }
    override fun onResume() {
        super.onResume()
        mapView.onResume()
        updatePermissionChip()
        if (map != null) updateFix()
        shops?.fog()
    }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() { Weather.unwatch(sky); weather.stop(); mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() {
        photo?.cancel()
        mapView.onDestroy()
        super.onDestroy()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView.onSaveInstanceState(outState)
    }

    /** Mira para ubicar un lugar: círculo con cruz del color del mundo elegido. */
    private inner class CrosshairView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val cx = width / 2f
            val cy = height / 2f
            val r = min(width, height) / 2f - 6f * d
            fun stroke(color: Int, w: Float) {
                paint.color = color
                paint.strokeWidth = w
                canvas.drawCircle(cx, cy, r, paint)
                canvas.drawLine(cx - r - 4f * d, cy, cx - r * 0.4f, cy, paint)
                canvas.drawLine(cx + r * 0.4f, cy, cx + r + 4f * d, cy, paint)
                canvas.drawLine(cx, cy - r - 4f * d, cx, cy - r * 0.4f, paint)
                canvas.drawLine(cx, cy + r * 0.4f, cx, cy + r + 4f * d, paint)
            }
            stroke(Color.argb(200, 0, 0, 0), 5f * d)
            stroke(look().color(Tint.ME), 2.5f * d)
        }
    }

    companion object {
        private const val REQ_FOREGROUND = 1
        private const val REQ_BACKGROUND = 2
        const val REQ_WALLPAPER = 3
        private const val REQ_HOME = 6
        /** Qué panel abrir al entrar desde el tutorial. */
        const val EXTRA_PANEL = "panel"
        const val PLACES = "lugares"
        const val LINES = "lineas"
        const val STYLES = "estilos"
        const val ICONS = "iconos"
        const val OFFLINE = "sin_internet"
        const val FOG = "niebla"
        const val WEATHER = "clima"
        const val SOUNDS = "sonidos"
        /** Id de la misión, rutina o contacto al que le falta el punto en el mapa. */
        const val EXTRA_SPOT = "punto"
        const val EXTRA_PIN = "marca"
        private const val REQ_EXPORT = 4
        private const val REQ_IMPORT = 5
        private const val MIN_ZOOM = 12.0
        /** Para ver entero el recorrido de una línea; de acá a [MIN_ZOOM] el fondo no cambia. */
        private const val WIDE_ZOOM = 8.0
        private const val MAX_ZOOM = 18.0
    }
}
