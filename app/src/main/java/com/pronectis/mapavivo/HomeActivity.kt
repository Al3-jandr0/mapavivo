package com.pronectis.mapavivo

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import kotlin.concurrent.thread

/**
 * Pantalla de inicio: el mapa ocupa todo, se mueve y se toca. Encima van el reloj, la próxima misión, las apps
 * elegidas al costado y el botón que abre la lista completa.
 */
class HomeActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var apps: Apps
    private lateinit var overlay: MapOverlay
    private lateinit var hud: Hud
    private lateinit var side: LinearLayout
    private lateinit var recenter: View
    private lateinit var drawer: LinearLayout
    private lateinit var search: EditText
    private lateinit var root: FrameLayout
    private val grid = AppGrid()
    private val handler = Handler(Looper.getMainLooper())
    private val compass: Compass by lazy { Compass(this) { overlay.heading = compassHeading(); overlay.invalidate() } }

    /** Null en modo seguro. */
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var all: List<App> = emptyList()
    /** El mapa te sigue hasta que lo movés con el dedo. */
    private var following = true
    private var styleChanged = false
    private var stopLocation: (() -> Unit)? = null

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun look() = Look.of(this, prefs.world)
    private fun compassHeading(): Float? = compass.heading
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val safe = HomeGuard.starting(this)
        prefs = Prefs(this)
        apps = Apps(this)
        MissionStore.migrate(this)
        overlay = MapOverlay(this)
        if (!safe) {
            MapRenderer.ensureInit(this)
            mapView = MapView(this).also {
                it.onCreate(savedInstanceState)
                it.defaultFocusHighlightEnabled = false // Si no, con un botón físico Android aclara todo el mapa.
            }
        }
        setContentView(buildScreen(safe))
        paintBars()
        mapView?.getMapAsync(::onMapReady)
        prefs.sp.registerOnSharedPreferenceChangeListener(settingsChanged)
        apps.service.registerCallback(appsChanged, handler)
        loadApps()
    }

    // --- Pantalla ---

    private fun buildScreen(safe: Boolean): View {
        root = FrameLayout(this)
        root.setBackgroundColor(look().color(Tint.GROUND))
        mapView?.let { root.addView(it, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)) }
        root.addView(overlay, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        hud = Hud(this)
        root.addView(hud, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val controls = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        controls.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(side) },
            FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.END or Gravity.BOTTOM).apply { bottomMargin = dp(86); topMargin = dp(150) })
        controls.addView(Ui.roundButton(this, R.drawable.ic_apps, "Todas las apps") { openDrawer() }.apply {
            background = Ui.pressable(Ui.PINK, dp(32).toFloat())
        }, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.END or Gravity.BOTTOM).apply { bottomMargin = dp(12) })
        recenter = Ui.roundButton(this, R.drawable.ic_locate, "Volver a mi ubicación") { follow() }.apply { visibility = View.GONE }
        controls.addView(recenter, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.START or Gravity.BOTTOM).apply { bottomMargin = dp(112) })
        if (safe) controls.addView(safeNotice(), FrameLayout.LayoutParams(dp(270), Ui.WRAP, Gravity.CENTER_VERTICAL or Gravity.START))
        insets(controls) { left, top, right, bottom ->
            controls.setPadding(dp(16) + left, top, dp(14) + right, bottom)
            hud.bottomSpace = bottom
            hud.invalidate()
        }
        root.addView(controls, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        drawer = buildDrawer()
        root.addView(drawer, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        return root
    }

    private fun insets(view: View, use: (Int, Int, Int, Int) -> Unit) = view.setOnApplyWindowInsetsListener { _, insets ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            use(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            use(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        }
        insets
    }

    private fun safeNotice() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.rounded(Ui.SHEET, dp(20).toFloat())
        setPadding(dp(18), dp(16), dp(18), dp(16))
        addView(Ui.text(context, "El inicio se cerró dos veces seguidas, así que arrancó sin el mapa. Tus apps andan igual.", 15f))
        addView(Ui.wideButton(context, "Probar con el mapa", Ui.PINK, Ui.DARK) { HomeGuard.steady(this@HomeActivity); recreate() },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(14) })
    }

    @Suppress("DEPRECATION")
    private fun paintBars() {
        val icons = if (Color.luminance(look().color(Tint.GROUND)) > 0.35f && drawer.visibility != View.VISIBLE)
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or icons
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
        m.setMinZoomPreference(3.0)
        m.setMaxZoomPreference(18.0)
        m.setStyle(MapRenderer.styleFor(this, prefs.world))
        m.moveCamera(CameraUpdateFactory.newCameraPosition(camera()))
        m.addOnCameraMoveListener { overlay.invalidate() }
        m.addOnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) { following = false; recenter.visibility = View.VISIBLE }
        }
        m.addOnMapClickListener { point ->
            ShopSheet.at(this, m, point)?.let { ShopSheet.show(this, it, ::refresh); true } ?: false
        }
        m.addOnMapLongClickListener { point -> root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); mapMenu(point); true }
        refresh()
    }

    private fun camera(): CameraPosition {
        val (lat, lon) = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        return CameraPosition.Builder().target(LatLng(lat, lon)).zoom(prefs.zoom.toDouble()).tilt(prefs.tilt).bearing(0.0).build()
    }

    private fun follow() {
        following = true
        recenter.visibility = View.GONE
        map?.animateCamera(CameraUpdateFactory.newCameraPosition(camera()))
    }

    private fun mapMenu(point: LatLng) = Ui.sheet(this, "Mapa", 0.6f, dim = true) { dialog, box ->
        fun option(label: String, action: () -> Unit) = box.addView(Ui.wideButton(this, label, Ui.FIELD, Color.WHITE) { dialog.dismiss(); action() },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
        option("Guardar este lugar") { PlaceSheet.show(this, point.latitude, point.longitude) { toast("Guardado: ${it.name}"); refresh() } }
        option("Misiones", ::openMissions)
        option("Estilos y ajustes") { startActivity(Intent(this, SettingsActivity::class.java)) }
    }

    private fun openMissions() =
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_OPEN, SettingsActivity.OPEN_MISSIONS))

    private fun refresh() {
        overlay.pins = Pin.of(this)
        overlay.fix = prefs.lastFix()
        overlay.accent = look().color(Tint.ME)
        overlay.invalidate()
        hud.refresh()
    }

    // Referencia fuerte: los ajustes solo guardan una débil.
    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_WORLD || key == Prefs.KEY_TWEAKS_REV) styleChanged = true
        if (key == Prefs.KEY_SIDE_APPS) showSide()
    }

    // --- Apps ---

    private val appsChanged = object : LauncherApps.Callback() {
        override fun onPackageRemoved(name: String?, user: UserHandle?) = loadApps()
        override fun onPackageAdded(name: String?, user: UserHandle?) = loadApps()
        override fun onPackageChanged(name: String?, user: UserHandle?) = loadApps()
        override fun onPackagesAvailable(names: Array<out String>?, user: UserHandle?, replacing: Boolean) = loadApps()
        override fun onPackagesUnavailable(names: Array<out String>?, user: UserHandle?, replacing: Boolean) = loadApps()
    }

    private fun loadApps() {
        thread {
            val found = apps.load()
            handler.post {
                if (isDestroyed) return@post
                all = found
                showSide()
                grid.filter(search.text.toString())
            }
        }
    }

    private fun open(app: App) {
        if (!apps.open(app)) toast("No se pudo abrir ${app.label}.")
    }

    private fun showSide() {
        side.removeAllViews()
        apps.side(all).forEach { app ->
            side.addView(ImageView(this).apply {
                setImageDrawable(app.icon.constantState?.newDrawable(resources) ?: app.icon)
                contentDescription = app.label
                setPadding(dp(5), dp(5), dp(5), dp(5))
                setOnClickListener { open(app) }
                setOnLongClickListener { appMenu(app); true }
            }, LinearLayout.LayoutParams(dp(58), dp(58)))
        }
    }

    /** Lo que se puede hacer con una app: sus accesos rápidos, ponerla al costado, ordenarla o desinstalarla. */
    private fun appMenu(app: App) = Ui.sheet(this, app.label, 0.75f, dim = true) { dialog, box ->
        fun option(label: String, action: () -> Unit) = box.addView(Ui.wideButton(this, label, Ui.FIELD, Color.WHITE) { dialog.dismiss(); action() },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
        val quick = apps.shortcuts(app)
        quick.forEach { shortcut -> option((shortcut.shortLabel ?: shortcut.longLabel ?: "Acceso").toString()) { apps.open(shortcut) } }
        if (quick.isNotEmpty()) box.addView(Ui.text(this, "Esta app", 13f, Ui.MUTED, bold = true).apply { setPadding(0, dp(18), 0, 0) })

        val now = apps.side(all)
        val at = now.indexOfFirst { it.key == app.key }
        fun move(to: Int) = apps.saveSide(now.toMutableList().apply { add(to, removeAt(at)) })
        if (at < 0) option("Poner en el inicio") {
            if (now.size >= Apps.MAX_SIDE) toast("Entran ${Apps.MAX_SIDE}. Sacá una primero.") else { apps.saveSide(now + app); toast("Agregada al inicio") }
        } else {
            if (at > 0) option("Subir") { move(at - 1) }
            if (at < now.size - 1) option("Bajar") { move(at + 1) }
            option("Sacar del inicio") { apps.saveSide(now - now[at]) }
        }
        option("Información de la app") { apps.showInfo(app) }
        if (!app.isSystem) option("Desinstalar") { apps.uninstall(app) }
    }

    private fun buildDrawer() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        isClickable = true // Lo que se toque acá no llega al mapa.
        setBackgroundColor(0xF514161C.toInt())
        insets(this) { left, top, right, bottom -> setPadding(dp(16) + left, dp(12) + top, dp(16) + right, bottom) }
        search = Ui.field(context, "Buscar app").apply {
            imeOptions = EditorInfo.IME_ACTION_GO
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(text: Editable) = grid.filter(text.toString())
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            })
            setOnEditorActionListener { _, _, _ -> grid.shown.firstOrNull()?.let(::open); true }
        }
        addView(search, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        addView(GridView(context).apply {
            numColumns = 4
            verticalSpacing = dp(10)
            clipToPadding = false
            setPadding(0, dp(16), 0, dp(16))
            selector = Ui.rounded(Color.TRANSPARENT, 0f)
            adapter = grid
            setOnItemClickListener { _, _, at, _ -> open(grid.shown[at]) }
            setOnItemLongClickListener { _, _, at, _ -> appMenu(grid.shown[at]); true }
        }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
    }

    private fun openDrawer() {
        search.setText("")
        drawer.alpha = 0f
        drawer.visibility = View.VISIBLE
        drawer.animate().alpha(1f).setDuration(140)
        paintBars()
    }

    private fun closeDrawer() {
        if (drawer.visibility != View.VISIBLE) return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
        drawer.animate().cancel()
        drawer.visibility = View.GONE
        paintBars()
    }

    private inner class AppGrid : BaseAdapter() {
        var shown: List<App> = emptyList()
            private set

        /** Primero las que empiezan con lo escrito, después las que lo tienen en el medio. */
        fun filter(text: String) {
            val query = App.plain(text)
            shown = if (query.isEmpty()) all else all.filter { query in it.search }.sortedBy { !it.search.startsWith(query) }
            notifyDataSetChanged()
        }

        override fun getCount() = shown.size
        override fun getItem(at: Int) = shown[at]
        override fun getItemId(at: Int) = at.toLong()
        override fun getView(at: Int, old: View?, parent: ViewGroup): View {
            val cell = old as? LinearLayout ?: LinearLayout(this@HomeActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
                addView(ImageView(context), LinearLayout.LayoutParams(dp(52), dp(52)))
                addView(Ui.text(context, "", 12f).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                    LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(6) })
            }
            val app = shown[at]
            (cell.getChildAt(0) as ImageView).setImageDrawable(app.icon)
            (cell.getChildAt(1) as TextView).text = app.label
            cell.contentDescription = app.label
            return cell
        }
    }

    /** Reloj y tarjeta de misión. Lo demás deja pasar el toque al mapa. */
    private inner class Hud(context: Context) : View(context) {
        private val clock = ClockPainter(context)
        private val painter = PinPainter(context)
        private var look: Look = this@HomeActivity.look()
        private var places: List<Place> = emptyList()
        private var missions: List<Mission> = emptyList()
        private var clockArea = RectF()
        private var cardArea: RectF? = null
        var bottomSpace = 0

        fun refresh() {
            look = this@HomeActivity.look()
            places = PlaceStore.all(context)
            missions = MissionStore.sorted(MissionStore.open(context), places, prefs.lastFix())
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            clockArea = clock.area(prefs, width, height)
            clock.draw(canvas, prefs, look, width, height)
            cardArea = null
            if (!prefs.showHud || missions.isEmpty()) return
            // Abajo a la izquierda, dejando lugar a la columna de apps.
            val right = width - dp(76)
            val top = height - bottomSpace - dp(12 + 88).toFloat()
            painter.drawCard(canvas, missions, places, prefs.lastFix(), right, top)
            cardArea = RectF(dp(16).toFloat(), top, right - dp(16).toFloat(), top + dp(88))
        }

        private fun target(event: MotionEvent): (() -> Unit)? = when {
            cardArea?.contains(event.x, event.y) == true -> ::openMissions
            clockArea.contains(event.x, event.y) -> { -> if (!ClockPainter.openAlarms(this@HomeActivity)) toast("No encontré la app de alarmas.") }
            else -> null
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val target = target(event)
            if (event.action == MotionEvent.ACTION_DOWN) return target != null
            if (event.action == MotionEvent.ACTION_UP) target?.invoke()
            return true
        }
    }

    // --- Ciclo de vida ---

    /** El sistema avisa cada minuto y si se cambia la hora. */
    private val clockTick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = hud.invalidate()
    }
    private val steady = Runnable { HomeGuard.steady(this) }

    /** Se tocó el botón de inicio estando ya en el inicio. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        closeDrawer()
        if (!following) follow()
    }

    @Deprecated("La versión nueva exige AndroidX.")
    @Suppress("DEPRECATION", "MissingSuperCall")
    override fun onBackPressed() {
        // Desde el inicio no hay adónde volver.
        if (drawer.visibility == View.VISIBLE) closeDrawer() else if (!following) follow() else if (!HomeSetup.isDefault(this)) finish()
    }

    override fun onStart() {
        super.onStart()
        mapView?.onStart()
        if (styleChanged) {
            styleChanged = false
            map?.setStyle(MapRenderer.styleFor(this, prefs.world))
            root.setBackgroundColor(look().color(Tint.GROUND))
            paintBars()
        }
        refresh()
        if (following) map?.moveCamera(CameraUpdateFactory.newCameraPosition(camera()))
        registerReceiver(clockTick, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        stopLocation = LocationHelper.watch(this) { location ->
            prefs.saveFix(location.latitude, location.longitude)
            refresh()
            if (following) map?.animateCamera(CameraUpdateFactory.newLatLng(LatLng(location.latitude, location.longitude)))
        }
        if (prefs.motion != Motion.QUIETO) compass.start()
        handler.postDelayed(steady, HomeGuard.STEADY_MS)
    }

    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }

    override fun onStop() {
        handler.removeCallbacks(steady)
        HomeGuard.steady(this) // Llegó a irse por las buenas.
        compass.stop()
        stopLocation?.invoke()
        stopLocation = null
        unregisterReceiver(clockTick)
        closeDrawer()
        mapView?.onStop()
        super.onStop()
    }

    override fun onLowMemory() { super.onLowMemory(); mapView?.onLowMemory() }

    override fun onDestroy() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(settingsChanged)
        apps.service.unregisterCallback(appsChanged)
        mapView?.onDestroy()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView?.onSaveInstanceState(outState)
    }
}
