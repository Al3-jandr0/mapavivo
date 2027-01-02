package com.pronectis.mapavivo

import android.app.Activity
import android.content.pm.ShortcutInfo
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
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
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pantalla de inicio: el mapa ocupa todo, se mueve y se toca. Encima van el reloj, la próxima misión, las apps
 * elegidas al costado y el botón que abre la lista completa.
 */
open class HomeActivity : Activity(), Home {
    private lateinit var prefs: Prefs
    private lateinit var apps: Apps
    private lateinit var icons: AppIcons
    private lateinit var overlay: MapOverlay
    private lateinit var hud: Hud
    private lateinit var weather: WeatherView
    /** Cambiaron los avisos o la canción. */
    private val notices = { marks(); music() }
    /** Llegó el clima o se cambió cómo se ve: puede mover lo que va debajo del reloj. */
    private val sky = { weather.start(); overlay.invalidate(); hud.invalidate(); showSide() }
    /** Donde van las apps elegidas; [AppsLayout] decide cómo. */
    private lateinit var side: FrameLayout
    private lateinit var tools: LinearLayout
    private lateinit var musicBar: MusicBar
    private val sideIcons = mutableListOf<Pair<App, NoticeIcon>>()
    /** Borde de abajo de la tarjeta de misión y lo que hay que dejarle a la columna de apps, para ubicar la música. */
    private var cardBottom = 0
    private var cardStart = 0
    private var cardEnd = 0
    private lateinit var cameraButton: ImageButton
    /** Guarda a los otros tres cuando se pidió tenerlos plegados. */
    private lateinit var foldButton: ImageButton
    private var unfolded = false
    private var toolsSide = Gravity.START
    private var toolsBottom = 0
    /** Cuánto se levanta lo de abajo mientras se acomoda el inicio. */
    private var lift = 0
    private lateinit var subteButton: ImageButton
    private lateinit var busButton: ImageButton
    private var transit: TransitSheet? = null
    private lateinit var controls: FrameLayout
    private lateinit var recenter: View
    private lateinit var drawer: LinearLayout
    private lateinit var search: EditText
    private lateinit var drawerButton: ImageButton
    private lateinit var minis: LinearLayout
    private lateinit var root: FrameLayout
    private var tour: Tour? = null
    private var barTop = 0
    private var barBottom = 0
    private val grid = AppGrid()
    private val plan by lazy { DrawerPlan(prefs) }
    private val handler = Handler(Looper.getMainLooper())
    private val compass: Compass by lazy { Compass(this) { overlay.heading = compassHeading(); overlay.invalidate() } }

    /** Null en modo seguro. */
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var shops: ShopView? = null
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
        icons = AppIcons(this)
        MissionStore.migrate(this)
        overlay = MapOverlay(this)
        if (!safe) {
            MapRenderer.ensureInit(this)
            mapView = MapRenderer.view(this, prefs.world).also {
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
        startTour(intent)
    }

    // --- Pantalla ---

    private fun buildScreen(safe: Boolean): View {
        root = FrameLayout(this)
        root.setBackgroundColor(look().color(Tint.GROUND))
        mapView?.let { root.addView(it, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)) }
        weather = WeatherView(this)
        mapView?.let(weather::after)
        root.addView(weather, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        root.addView(overlay, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        hud = Hud(this)
        root.addView(hud, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        controls = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        side = FrameLayout(this)
        controls.addView(side, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        drawerButton = Ui.roundButton(this, R.drawable.ic_apps, "Todas las apps") { openDrawer() }.apply {
            setOnLongClickListener { IconSheet.show(this@HomeActivity, onlyDrawer = true); true }
        }
        paintDrawerButton()
        controls.addView(drawerButton, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.END or Gravity.BOTTOM).apply { bottomMargin = dp(12) })
        recenter = Ui.roundButton(this, R.drawable.ic_locate, "Volver a mi ubicación") { follow() }.apply { visibility = View.GONE }
        fun tool(icon: Int, label: String, run: () -> Unit) = Ui.roundButton(this, icon, label) { if (unfolded) unfold(true); run() }.apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        cameraButton = tool(R.drawable.l_sliders, "Ajustar la cámara", ::cameraSheet)
        Skin.bind(cameraButton) {
            it.background = Ui.pressable(Skin.fade(Skin.now.pin, 0xD9), Ui.dp(it.context, 32).toFloat())
            it.setColorFilter(Color.WHITE)
        }
        subteButton = tool(R.drawable.l_train_front, "Recorridos del subte") { transit?.toggle() }
        busButton = tool(R.drawable.l_bus, "Líneas de colectivo") { transit?.open() }
        foldButton = tool(R.drawable.l_layers, "Botones del mapa") {}.apply {
            elevation = 0f // Con sombra no se vería transparente.
            setOnClickListener { unfold(!unfolded) }
        }
        Skin.bind(foldButton) {
            it.background = Ui.pressable(Skin.fade(Skin.now.pin, 0x66), Ui.dp(it.context, 32).toFloat())
            it.setColorFilter(0xD9FFFFFF.toInt())
        }
        paintTransit()
        tools = LinearLayout(this).apply { clipChildren = false; clipToPadding = false }
        // Un toque entre dos botones, o apenas arriba, es para el más cercano.
        tools.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) (0 until tools.childCount).map(tools::getChildAt).filter { it.isShown }.minByOrNull { kotlin.math.abs((it.left + it.right) / 2 - event.x) }?.performClick()
            true
        }
        (recenter as ImageButton).scaleType = ImageView.ScaleType.FIT_CENTER
        musicBar = MusicBar(this) { if (!Notices.openPlayer(this)) Notices.song?.let { song -> all.firstOrNull { it.component.packageName == song.app }?.let(::open) } }
        musicBar.visibility = View.GONE
        controls.addView(musicBar, FrameLayout.LayoutParams(Ui.MATCH, dp(MUSIC)))
        controls.addView(tools, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        if (safe) controls.addView(safeNotice(), FrameLayout.LayoutParams(dp(270), Ui.WRAP, Gravity.CENTER_VERTICAL or Gravity.START))
        insets(controls) { left, top, right, bottom ->
            controls.setPadding(dp(16) + left, top, dp(14) + right, bottom)
            hud.bottomSpace = bottom
            barTop = top
            barBottom = bottom
            tour?.room(top, bottom)
            hud.invalidate()
            placeTools()
        }
        root.addView(controls, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        drawer = buildDrawer()
        root.addView(drawer, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        return root
    }

    /** Prendido, el botón del subte queda del color principal; el de colectivos, cuando hay una línea puesta. */
    private fun paintTransit() = listOf(subteButton to prefs.subte, busButton to (prefs.bus != null)).forEach { (button, on) ->
        Skin.bind(button) {
            it.background = Ui.pressable(if (on) Skin.now.accent else Skin.fade(Skin.now.pin, 0xD9), Ui.dp(it.context, 32).toFloat())
            (it as ImageButton).setColorFilter(if (on) Skin.now.base else Color.WHITE)
        }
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
        val light = Color.luminance(look().color(Tint.GROUND)) > 0.35f && drawer.visibility != View.VISIBLE
        // El reloj de arriba lleva un velo que pasa por debajo de la barra de estado: oscuro con letras claras, y al revés.
        val dark = if (prefs.clockPlace < 0.1f && drawer.visibility != View.VISIBLE) !ClockPainter.lightText(prefs, look()) else light
        val icons = (if (dark) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0) or
            (if (light) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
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
        m.moveCamera(CameraUpdateFactory.newCameraPosition(camera()))
        shops = ShopView(this, m)
        m.setStyle(shops?.style(prefs.world))
        transit = TransitSheet(this, shops!!, ::refresh) { following = false; recenter.visibility = View.VISIBLE }
        m.addOnCameraMoveListener { overlay.invalidate() }
        m.addOnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) { unfold(false); following = false; recenter.visibility = View.VISIBLE }
        }
        m.addOnMapClickListener { point ->
            overlay.pinAt(point)?.let { PinSheet.show(this, it, ::refresh); return@addOnMapClickListener true }
            (transit?.station(point) ?: ShopSheet.at(this, m, point))?.let { ShopSheet.show(this, it, transit, ::refresh); true } ?: false
        }
        m.addOnMapLongClickListener { point -> root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); mapMenu(point); true }
        refresh()
    }

    private fun camera(): CameraPosition {
        val (lat, lon) = prefs.lastFix() ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)
        return CameraPosition.Builder().target(LatLng(lat, lon)).zoom(prefs.zoom.toDouble()).tilt(prefs.tilt).bearing(prefs.bearing.toDouble()).build()
    }

    private fun follow() {
        following = true
        recenter.visibility = View.GONE
        map?.animateCamera(CameraUpdateFactory.newCameraPosition(camera()))
    }

    private fun mapMenu(point: LatLng) = Ui.sheet(this, "Mapa", 0.6f, dim = false, beside = true) { dialog, box ->
        fun action(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
        box.addView(Ui.actions(this, listOf(
            action(R.drawable.l_pin, "Guardar", "Guardar este lugar") { PlaceSheet.show(this, point.latitude, point.longitude) { toast("Guardado: ${it.name}"); refresh() } },
            action(R.drawable.l_flag, "Misiones", "Misiones", ::openMissions),
            action(R.drawable.l_bus, "Líneas", "Líneas de colectivo y subte") { transit?.search() },
            action(R.drawable.l_cloud_rain, "Clima", "Clima") { WeatherSheet.show(this) },
        )))
        box.addView(Ui.actions(this, listOf(
            action(R.drawable.l_sliders, "Cámara", "Ajustar la cámara", ::cameraSheet),
            action(R.drawable.l_cloud, "Niebla", "Niebla de guerra") { FogSheet.show(this, map) },
            action(R.drawable.l_bell, "Avisos", "Avisos y música") { NoticeSheet.show(this) },
            action(R.drawable.l_settings, "Ajustes", "Estilos y ajustes") { startActivity(MiniApp.CONFIG.intent(this)) },
        )), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
        box.addView(Ui.actions(this, listOf(
            action(R.drawable.l_grid, "Apps", "Orden y tamaño de las apps", ::layoutSheet),
            action(R.drawable.l_palette, "Íconos", "Íconos de las apps") { IconSheet.show(this) },
            action(R.drawable.l_clock, "Reloj", "Reloj") { clockSettings() },
        )), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
    }

    /** Zoom, giro e inclinación, con el mapa a la vista. Valen también para el fondo de pantalla. */
    private fun cameraSheet() {
        Ui.sheet(this, "Cámara", 0.5f, dim = false, beside = true) { dialog, box ->
            fun move() {
                val m = map ?: return
                val at = m.cameraPosition.target ?: return
                m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(camera()).target(at).build()))
            }
            box.addView(Ui.slider(this, "Zoom", 13f, 18f, prefs.zoom) { prefs.zoom = it; move() })
            val turn = Ui.slider(this, "Giro", -180f, 180f, prefs.bearing) { prefs.bearing = if (kotlin.math.abs(it) < 5f) 0f else it; move() }
            box.addView(turn)
            box.addView(Ui.slider(this, "Inclinación", 0f, Prefs.MAX_TILT, prefs.tilt.toFloat()) {
                prefs.tilt3d = it >= Prefs.MIN_TILT
                if (prefs.tilt3d) prefs.tiltAmount = it
                move()
            })
            box.addView(Ui.wideButton(this, "Norte arriba", Ui.FIELD, Color.WHITE) { prefs.bearing = 0f; move(); dialog.dismiss() }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
        }
    }

    /** Orden y tamaño de las apps, y lugar de los botones. Lo de abajo se levanta mientras tanto, para ver el cambio por encima del panel. */
    private fun layoutSheet() {
        Ui.sheet(this, "Orden del inicio", 0.56f, dim = false) { _, box ->
            box.addView(Ui.chips(this, AppsLayout.entries.map { it.title }, prefs.appsLayout.ordinal) { prefs.appsLayout = AppsLayout.entries[it] })
            box.addView(Ui.slider(this, "Tamaño de las apps", Prefs.MIN_APPS, Prefs.MAX_APPS, prefs.appsSize) { prefs.appsSize = it }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(14) })
            box.addView(Ui.iconText(this, "Botones del mapa", 14f, Ui.MUTED), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8); bottomMargin = dp(8) })
            box.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.chips(context, listOf("Abajo", "Arriba"), if (prefs.toolsTop) 1 else 0) { prefs.toolsTop = it == 1 }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(Switch(context).skin().apply {
                    text = "Plegarlos"
                    Ui.lead(this, text)
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    minHeight = dp(44)
                    isChecked = prefs.toolsFold
                    setOnCheckedChangeListener { _, on -> unfolded = false; prefs.toolsFold = on }
                })
            })
            box.addView(Ui.slider(this, "Tamaño de los botones", Prefs.MIN_TOOLS, Prefs.MAX_TOOLS, prefs.toolsSize) { prefs.toolsSize = it }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
        }.setOnDismissListener { raise(0) }
        raise(dp(LIFT))
    }

    private fun raise(by: Int) {
        lift = by
        listOf(side, drawerButton, musicBar).forEach { it.animate().translationY(-by.toFloat()) }
        placeTools()
        hud.invalidate()
    }

    private fun openMissions() =
        startActivity(MiniApp.MISIONES.intent(this))

    /** Al cambiar el día aparecen las rutinas que tocan y lo de ayer queda atrasado. */
    private var shownDay = LocalDate.now()

    private fun refresh() {
        shownDay = LocalDate.now()
        overlay.pins = Pin.of(this)
        overlay.fix = prefs.lastFix()
        overlay.accent = look().color(Tint.ME)
        overlay.invalidate()
        shops?.fog()
        hud.refresh()
        music()
        if (started) Sfx.stars(this)
    }

    // Referencia fuerte: los ajustes solo guardan una débil.
    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_WORLD || key == Prefs.KEY_TWEAKS_REV) { styleChanged = true; if (started) handler.post(restyle) }
        if (key == Prefs.KEY_WEATHER_FORCE) weather.invalidate()
        if (key == Prefs.KEY_WEATHER || key == Prefs.KEY_WEATHER_CLOCK || key == Prefs.KEY_WEATHER_MAP) sky()
        if (key == Prefs.KEY_NOTICE_MARK || key == Prefs.KEY_MUSIC_BAR) notices()
        if (key == Prefs.KEY_TRANSIT_REV) { shops?.transit(); paintTransit() }
        if (key == Prefs.KEY_SIDE_APPS || key == Prefs.KEY_APPS_LAYOUT || key == Prefs.KEY_APPS_SIZE) showSide()
        if (key == Prefs.KEY_TOOLS_TOP || key == Prefs.KEY_TOOLS_SIZE || key == Prefs.KEY_TOOLS_FOLD) placeTools()
        if (key == Prefs.KEY_APP_ICONS || key?.startsWith(Prefs.KEY_ICON_STYLE) == true || key?.startsWith(Prefs.KEY_ICON_BACK) == true || key?.startsWith(Prefs.KEY_ICON_INK) == true || key == Prefs.KEY_ICONS_LIST) showIcons()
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
                icons.reset()
                showSide()
                grid.filter(search.text.toString())
            }
        }
    }

    private fun open(app: App) {
        Sfx.play(Cue.TAP)
        if (apps.open(app)) plan.used(app) else toast("No se pudo abrir ${app.label}.")
    }

    final override var room = Rect()
        private set

    private fun showSide() {
        side.removeAllViews()
        val chosen = apps.side(all)
        val scale = prefs.appsSize
        val w = dp((58 * scale).roundToInt())
        val h = dp((54 * scale).roundToInt())
        sideIcons.clear()
        val views = chosen.map { app ->
            NoticeIcon(this).apply {
                sideIcons += app to this
                setImageDrawable(icons.of(app, chosen).let { it.constantState?.newDrawable(resources) ?: it })
                setPadding(dp(5), dp(3), dp(5), dp(3))
                setOnClickListener { open(app) }
                setOnLongClickListener { appMenu(app); true }
            }
        }
        val layout = prefs.appsLayout
        val mirrored = layout == AppsLayout.IZQUIERDA
        drawerButton.layoutParams = FrameLayout.LayoutParams(dp(62), dp(62), Gravity.BOTTOM or when (layout) {
            AppsLayout.IZQUIERDA -> Gravity.START
            AppsLayout.CENTRO -> Gravity.CENTER_HORIZONTAL
            else -> Gravity.END
        }).apply { bottomMargin = dp(12) }
        // Todo se mide desde abajo: el botón del cajón ocupa 12 + 62 y la tarjeta de misión 88.
        var cardBottom = dp(12)
        var cardSide = dp(76)
        fun place(view: View, width: Int, height: Int, gravity: Int, bottom: Int, end: Int = 0) =
            side.addView(view, FrameLayout.LayoutParams(width, height, gravity or Gravity.BOTTOM).apply { bottomMargin = bottom; marginEnd = end; topMargin = dp(150) })
        fun column(gravity: Int) = place(ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; views.forEach { addView(it, LinearLayout.LayoutParams(w, h)) } })
        }, Ui.WRAP, Ui.WRAP, gravity, dp(86)).also {
            // Con el reloj gigante del mismo lado, la columna empieza debajo.
            val clock = clockArea() ?: return@also
            val over = if (mirrored) clock.left < dp(16) + w else clock.right > hud.width - dp(14) - w
            val from = clock.bottom.toInt() - barTop + dp(8)
            val column = side.getChildAt(side.childCount - 1).layoutParams as FrameLayout.LayoutParams
            if (over && clock.bottom < hud.height * 0.55f && from > column.topMargin) column.topMargin = from
        }
        when (layout) {
            AppsLayout.DERECHA -> column(Gravity.END)
            AppsLayout.IZQUIERDA -> column(Gravity.START)
            AppsLayout.CENTRO -> {
                // Como en los bocetos: dos apps de cada lado del botón. El resto va en renglones de cinco, arriba.
                val tall = maxOf(h, dp(62))
                val first = views.take(4)
                val left = (first.size + 1) / 2
                place(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    views.drop(4).chunked(5).reversed().forEach { row ->
                        addView(LinearLayout(context).apply {
                            gravity = Gravity.CENTER_HORIZONTAL
                            weightSum = 5f
                            row.forEach { addView(it, LinearLayout.LayoutParams(0, h, 1f)) }
                        }, LinearLayout.LayoutParams(Ui.MATCH, h).apply { bottomMargin = dp(4) })
                    }
                    if (first.isNotEmpty()) addView(LinearLayout(context).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        fun gap(count: Int) = repeat(count) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
                        gap(2 - left)
                        first.forEachIndexed { i, view -> if (i == left) gap(1); addView(view, LinearLayout.LayoutParams(0, h, 1f)) }
                        gap(if (first.size == 1) 3 else 2 - (first.size - left))
                    }, LinearLayout.LayoutParams(Ui.MATCH, tall))
                }, Ui.MATCH, Ui.WRAP, Gravity.START, dp(12))
                cardBottom = dp(24) + tall + (h + dp(4)) * (((views.size - 4).coerceAtLeast(0) + 4) / 5)
                cardSide = 0
            }
            AppsLayout.BARRA -> {
                place(HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; views.forEach { addView(it, LinearLayout.LayoutParams(w, h)) } })
                }, Ui.MATCH, maxOf(h, dp(62)), Gravity.START, dp(12), dp(70))
                if (views.isNotEmpty()) { cardBottom = dp(24) + maxOf(h, dp(62)); cardSide = 0 }
            }
            AppsLayout.GRILLA -> {
                val rows = views.chunked(4)
                place(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    rows.forEach { row ->
                        addView(LinearLayout(context).apply {
                            row.forEach { addView(it, LinearLayout.LayoutParams(0, h, 1f)) }
                            repeat(4 - row.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
                        })
                    }
                }, Ui.MATCH, Ui.WRAP, Gravity.START, dp(12), dp(70))
                if (rows.isNotEmpty()) { cardBottom = dp(24) + maxOf(h * rows.size, dp(62)); cardSide = 0 }
            }
            AppsLayout.RUEDA -> {
                // Dos arcos alrededor del botón del cajón: tres apps en el de adentro y el resto en el de afuera.
                val inner = minOf(views.size, 3)
                val near = dp(34) + maxOf(w, h)
                val far = near + maxOf(w, h)
                views.forEachIndexed { i, view ->
                    val outer = i >= inner
                    val count = if (outer) views.size - inner else inner
                    val turn = Math.toRadians(if (count == 1) 45.0 else 90.0 * (if (outer) i - inner else i) / (count - 1))
                    val radius = if (outer) far else near
                    side.addView(view, FrameLayout.LayoutParams(w, h, Gravity.END or Gravity.BOTTOM).apply {
                        marginEnd = (dp(31) + radius * cos(turn) - w / 2).toInt()
                        bottomMargin = (dp(43) + radius * sin(turn) - h / 2).toInt()
                    })
                }
                if (views.isNotEmpty()) { cardBottom = dp(55) + (if (views.size > inner) far else near) + h / 2; cardSide = 0 }
            }
        }
        val edge = dp(12)
        room = when (layout) {
            AppsLayout.DERECHA -> Rect(edge, 0, maxOf(if (views.isEmpty()) 0 else w, dp(76)) + dp(4), edge)
            AppsLayout.IZQUIERDA -> Rect(maxOf(if (views.isEmpty()) 0 else w, dp(76)) + dp(4), 0, edge, edge)
            else -> Rect(edge, 0, edge, maxOf(cardBottom, dp(86)))
        }
        hud.cardBottom = cardBottom
        hud.cardLeft = if (mirrored) cardSide else 0
        hud.cardRight = if (mirrored) 0 else cardSide
        hud.invalidate()
        toolsSide = if (mirrored) Gravity.END else Gravity.START
        this.cardBottom = cardBottom
        // La columna de apps empieza un poco más abajo que la tarjeta: la música va al lado, sin taparla.
        val column = if (views.isNotEmpty() && (mirrored || layout == AppsLayout.DERECHA)) w + dp(8) else 0
        cardStart = if (mirrored) maxOf(cardSide, column) else 0
        cardEnd = if (mirrored) dp(2) else maxOf(cardSide + dp(2), column)
        marks()
        music()
    }

    /** Las marcas de avisos, en las apps del inicio y en la lista. */
    private fun marks() {
        sideIcons.forEach { (app, icon) -> mark(app, icon) }
        if (drawer.visibility == View.VISIBLE) grid.notifyDataSetChanged()
    }

    private fun mark(app: App, icon: NoticeIcon, spoken: View = icon) {
        val count = if (MiniApp.of(app) != null) 0 else Notices.counts[app.component.packageName] ?: 0
        val mark = prefs.noticeMark
        icon.notices(count, mark)
        spoken.contentDescription = app.label + if (count == 0 || mark == NoticeMark.NADA) "" else if (count == 1) ", 1 aviso" else ", $count avisos"
    }

    /** La canción va sobre la tarjeta de misión, o en su lugar si no hay. Los botones del mapa se corren para arriba. */
    private fun music() {
        val song = Notices.song.takeIf { prefs.musicBar }
        val card = hud.hasCard()
        musicBar.visibility = if (song == null) View.GONE else View.VISIBLE
        if (song != null) {
            musicBar.show(song)
            val bottom = cardBottom + if (card) dp(96) else 0
            val now = musicBar.layoutParams as FrameLayout.LayoutParams
            if (now.bottomMargin != bottom || now.marginStart != cardStart || now.marginEnd != cardEnd || now.gravity != Gravity.BOTTOM)
                musicBar.layoutParams = FrameLayout.LayoutParams(Ui.MATCH, dp(MUSIC), Gravity.BOTTOM).apply { bottomMargin = bottom; marginStart = cardStart; marginEnd = cardEnd }
        }
        toolsBottom = cardBottom + dp(100) + if (song != null && card) dp(MUSIC + 8) else 0
        placeTools()
    }

    private fun clockArea() = if (hud.width == 0) null else hud.clockNow()

    /** Cámara, subte y colectivos: abajo, sobre la tarjeta de misión, o arriba, debajo del reloj. Plegados, queda un solo botón casi transparente. */
    private fun placeTools() {
        val top = prefs.toolsTop
        val fold = prefs.toolsFold
        val end = toolsSide == Gravity.END
        val list = buildList {
            if (fold) add(foldButton)
            if (!fold || unfolded) { add(cameraButton); add(subteButton); add(busButton) }
            add(recenter)
        }.let { if (end) it.reversed() else it }
        foldButton.setImageResource(if (unfolded) R.drawable.l_x else R.drawable.l_layers)
        foldButton.contentDescription = if (unfolded) "Guardar los botones" else "Botones del mapa"
        val size = (dp(40) * prefs.toolsSize).roundToInt()
        if ((0 until tools.childCount).map(tools::getChildAt) != list || list[0].layoutParams.width != size) {
            tools.removeAllViews()
            list.forEach {
                val pad = if (it === recenter) size / 5 else size / 4
                it.setPadding(pad, pad, pad, pad)
                tools.addView(it, LinearLayout.LayoutParams(size, size).apply { if (end) marginStart = dp(10) else marginEnd = dp(10) })
            }
        }
        // Chicos se ven chicos, pero se siguen pudiendo tocar cómodo: el aire de arriba y abajo también cuenta.
        val air = maxOf(0, dp(44) - size) / 2
        tools.setPadding(0, air, 0, air)
        tools.layoutParams = FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, toolsSide or if (top) Gravity.TOP else Gravity.BOTTOM).apply {
            if (top) {
                var y = barTop + dp(8)
                clockArea()?.let { if (it.top < y + dp(50) && it.bottom > y) y = it.bottom.toInt() + dp(10) }
                topMargin = y - barTop - air
            } else bottomMargin = toolsBottom - air
        }
        tools.animate().translationY(if (top) 0f else -lift.toFloat())
    }

    private val refold = Runnable { unfold(false) }

    /** Se vuelven a guardar solos, salvo que el recorrido los esté mostrando. */
    private fun unfold(open: Boolean) {
        handler.removeCallbacks(refold)
        if (open && tour == null) handler.postDelayed(refold, FOLD_MS)
        if (unfolded == open) return
        unfolded = open
        placeTools()
    }

    private fun paintDrawerButton() {
        // Reemplaza a los colores de botón del mapa: este tiene los suyos.
        val (back, front) = icons.drawerColors()
        Skin.bind(drawerButton) {
            it.background = Ui.pressable(back, Ui.dp(it.context, 32).toFloat())
            it.setColorFilter(front)
        }
    }

    private fun showIcons() {
        icons.reset()
        paintDrawerButton()
        showSide()
        grid.notifyDataSetChanged()
    }

    /** Colores y dibujo para una app. Cada toque se aplica en el momento. */
    private fun iconPicker(app: App) {
        Ui.sheet(this, "Ícono de ${app.label}", 0.62f, dim = false) { _, box ->
            val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            box.addView(content, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            val inkScroll = IntArray(1)
            val backScroll = IntArray(1)
            var everyone = true // Los colores se cambian para todas juntas, salvo que se pida lo contrario.
            fun paint() {
                content.removeAllViews()
                val now = icons.choice(app) ?: IconChoice()
                fun set(choice: IconChoice?) { icons.choose(app, choice); icons.reset(); paint() }
                fun color(ink: IconTone?, back: IconTone?) {
                    if (!everyone) { set(now.copy(ink = ink, tone = back, original = false)); return }
                    if (now.original) icons.choose(app, now.copy(original = false))
                    icons.reset()
                    icons.paintAll(ink, back)
                    icons.reset()
                    paint()
                }
                val ink = if (everyone) prefs.iconInk else now.ink
                val back = if (everyone) prefs.iconBack else now.tone
                val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                top.addView(ImageView(this).apply { setImageDrawable(icons.draw(app, icons.choice(app))) }, LinearLayout.LayoutParams(dp(52), dp(52)))
                fun action(label: String, run: () -> Unit) = top.addView(Ui.text(this, label, 13f, bold = true).apply {
                    gravity = Gravity.CENTER
                    minHeight = dp(44)
                    background = Ui.pressable(Ui.FIELD, dp(22).toFloat())
                    setOnClickListener { run() }
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(8) })
                action("Automático") { set(null) }
                action("Su silueta") { set(now.copy(kind = null, own = true, original = false)) }
                action("Original") { set(IconChoice(original = true)) }
                content.addView(top)
                content.addView(Ui.text(this, "Cambiar el color de", 13f, Ui.MUTED, bold = true), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16); bottomMargin = dp(8) })
                content.addView(Ui.chips(this, listOf("Todas las apps", "Solo esta"), if (everyone) 0 else 1) { everyone = it == 0; paint() })
                content.addView(IconSheet.tones(this, "Color del ícono", ink, inkScroll) { color(it, back) },
                    LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16) })
                content.addView(IconSheet.tones(this, "Color del fondo", back, backScroll) { color(ink, it) },
                    LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(14) })
                content.addView(Ui.text(this, "Dibujo", 13f, Ui.MUTED, bold = true), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16) })
                AppKind.entries.chunked(PER_ROW).forEach { kinds ->
                    val row = LinearLayout(this)
                    kinds.forEach { kind ->
                        row.addView(ImageView(this).apply {
                            setImageDrawable(icons.sample(kind, now.tone, now.ink))
                            contentDescription = kind.title
                            alpha = if (now.kind == null || now.kind == kind) 1f else 0.55f
                            setOnClickListener { set(now.copy(kind = kind, original = false, own = false)) }
                        }, LinearLayout.LayoutParams(0, dp(44), 1f))
                    }
                    repeat(PER_ROW - kinds.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
                    content.addView(row, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
                }
            }
            paint()
        }
    }

    /** Lo que se puede hacer con una app: sus accesos rápidos, ponerla al costado, ordenarla o desinstalarla. */
    private fun appMenu(app: App) {
        var close = {}
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply { setImageDrawable(icons.draw(app, icons.choice(app))) }, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(Ui.text(context, app.label, 20f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
            if (MiniApp.of(app) == null) addView(ImageView(context).apply {
                setImageResource(R.drawable.l_info)
                setColorFilter(Ui.MUTED)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = Ui.pressable(Ui.SHEET, dp(22).toFloat())
                contentDescription = "Información de la app"
                setOnClickListener { close(); apps.showInfo(app) }
            }, LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        // Sin oscurecer, para ver cómo se mueve la app al ordenarla.
        Ui.sheet(this, app.label, 0.6f, dim = false, head = head) { dialog, box ->
            close = { dialog.dismiss() }
            apps.shortcuts(app).chunked(2).forEach { pair ->
                val row = LinearLayout(this)
                pair.forEachIndexed { i, shortcut -> row.addView(shortcutButton(shortcut, dialog), LinearLayout.LayoutParams(0, dp(46), 1f).apply { if (i > 0) marginStart = dp(8) }) }
                if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(8) })
                box.addView(row, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { bottomMargin = dp(8) })
            }
            val place = MiniUi.column(this)
            box.addView(place, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            fun paint() {
                place.removeAllViews()
                val now = apps.side(all)
                val at = now.indexOfFirst { it.key == app.key }
                // Al mover, el panel queda abierto para poder seguir.
                fun move(to: Int) { apps.saveSide(now.toMutableList().apply { add(to, removeAt(at)) }); paint() }
                val list = mutableListOf<Ui.Action>()
                if (at < 0) list += Ui.Action(R.drawable.l_plus, "Al inicio", "Poner en el inicio") {
                    dialog.dismiss()
                    if (now.size >= Apps.MAX_SIDE) toast("Entran ${Apps.MAX_SIDE}. Sacá una primero.") else { apps.saveSide(now + app); toast("Agregada al inicio") }
                } else {
                    val idle = Skin.now.edge
                    val upright = prefs.appsLayout == AppsLayout.DERECHA || prefs.appsLayout == AppsLayout.IZQUIERDA
                    list += Ui.Action(if (upright) R.drawable.l_arrow_up else R.drawable.l_left, if (upright) "Subir" else "Antes", color = if (at > 0) Color.WHITE else idle) { if (at > 0) move(at - 1) }
                    list += Ui.Action(if (upright) R.drawable.l_arrow_down else R.drawable.l_right, if (upright) "Bajar" else "Después", color = if (at < now.size - 1) Color.WHITE else idle) { if (at < now.size - 1) move(at + 1) }
                    list += Ui.Action(R.drawable.l_minus, "Sacar", "Sacar del inicio") { dialog.dismiss(); apps.saveSide(now - now[at]) }
                }
                list += Ui.Action(R.drawable.l_palette, "Ícono", "Cambiar ícono") { dialog.dismiss(); iconPicker(app) }
                if (!app.isSystem) list += Ui.Action(R.drawable.l_trash, "Desinstalar", color = Ui.PINK) { dialog.dismiss(); apps.uninstall(app) }
                if (MiniApp.of(app) == null) list.add(list.size - if (app.isSystem) 0 else 1, Ui.Action(R.drawable.l_folder, "Grupo", "Cambiar de grupo") {
                    dialog.dismiss()
                    plan.pick(this, app, all) { grid.filter(search.text.toString()) }
                })
                // Más de cuatro no entran cómodas en un renglón.
                list.chunked(if (list.size > 4) 3 else 4).forEach { part -> place.addView(Ui.actions(this, part), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { bottomMargin = dp(8) }) }
            }
            paint()
        }
    }

    private fun shortcutButton(shortcut: ShortcutInfo, dialog: Dialog) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = Ui.pressable(Ui.FIELD, dp(16).toFloat())
        setPadding(dp(12), 0, dp(12), 0)
        apps.icon(shortcut)?.let { addView(ImageView(context).apply { setImageDrawable(it) }, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(10) }) }
        addView(Ui.text(context, shortcut.shortLabel ?: shortcut.longLabel ?: "Acceso", 14f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        setOnClickListener { dialog.dismiss(); apps.open(shortcut) }
    }

    private fun buildDrawer() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        isClickable = true // Lo que se toque acá no llega al mapa.
        setBackgroundColor(Skin.now.drawer)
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
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(search, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.l_folder)
                setColorFilter(Color.WHITE)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = Ui.pressable(Ui.FIELD, dp(14).toFloat())
                contentDescription = "Ordenar las apps"
                tooltipText = contentDescription
                isFocusable = true
                setOnClickListener { plan.sheet(this@HomeActivity) { grid.filter(search.text.toString()) } }
            }, LinearLayout.LayoutParams(dp(50), dp(50)).apply { marginStart = dp(8) })
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        minis = MiniUi.column(context)
        // El nombre más largo decide la letra de todas.
        val wide = (resources.displayMetrics.widthPixels - dp(32)) / 4 - dp(6)
        val ink = Paint().apply { typeface = Typeface.DEFAULT_BOLD; textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics) }
        val letter = 13f * minOf(1f, wide / MiniApp.entries.maxOf { ink.measureText(it.title) })
        MiniApp.entries.chunked(4).forEachIndexed { i, part -> minis.addView(LinearLayout(context).apply { part.forEach { mini ->
            addView(MiniUi.column(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(MiniUi.square(context, IconPack.now.glyph(context, mini.glyph), 56), LinearLayout.LayoutParams(dp(56), dp(56)))
                addView(Ui.text(context, mini.title, letter, bold = true).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(6), 0, 0) })
                contentDescription = mini.title
                setOnClickListener { startActivity(mini.intent(context)) }
                setOnLongClickListener { all.firstOrNull { MiniApp.of(it) == mini }?.let(::appMenu); true }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }; repeat(4 - part.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) } }, MiniUi.below(context, if (i == 0) 0 else 12)) }
        addView(minis, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(18) })
        addView(ListView(context).apply {
            divider = null
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(16))
            selector = Ui.rounded(Color.TRANSPARENT, 0f)
            adapter = grid
        }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
    }

    /** El cajón se arma de nuevo con los colores de la paleta, abierto o cerrado como estaba. */
    private fun renewDrawer() {
        val at = root.indexOfChild(drawer)
        val open = drawer.visibility
        val text = search.text.toString()
        root.removeView(drawer)
        drawer = buildDrawer().apply { visibility = open }
        root.addView(drawer, at, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        search.setText(text)
        root.requestApplyInsets()
    }

    private fun openDrawer() {
        Sfx.play(Cue.OPEN)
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

    /** El cajón por renglones: el título de un grupo o hasta cuatro apps. */
    private inner class AppGrid : BaseAdapter() {
        var shown: List<App> = emptyList()
            private set
        private var rows: List<Any> = emptyList()

        /** Primero las que empiezan con lo escrito, después las que lo tienen en el medio. */
        fun filter(text: String) {
            val query = App.plain(text)
            minis.visibility = if (query.isEmpty()) View.VISIBLE else View.GONE
            // Sin buscar, las miniapps ya están arriba.
            shown = if (query.isEmpty()) all.filter { MiniApp.of(it) == null } else all.filter { query in it.search }.sortedBy { !it.search.startsWith(query) }
            rows = if (query.isNotEmpty()) shown.chunked(4) else plan.sort(shown).flatMap { (name, apps) -> if (name == null) apps.chunked(4) else listOf(name) + if (plan.isShut(name)) emptyList() else apps.chunked(4) }
            notifyDataSetChanged()
        }

        override fun getCount() = rows.size
        override fun getItem(at: Int) = rows[at]
        override fun getItemId(at: Int) = at.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(at: Int) = if (rows[at] is String) 0 else 1
        override fun isEnabled(at: Int) = false

        override fun getView(at: Int, old: View?, parent: ViewGroup): View = (rows[at] as? String)?.let { head(it, old) } ?: apps(rows[at] as List<*>, old)

        private fun head(name: String, old: View?): View {
            val view = old as? LinearLayout ?: MiniUi.row(this@HomeActivity).apply {
                setPadding(dp(8), dp(14), dp(8), dp(4))
                addView(MiniUi.label(context, ""), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(ImageView(context).apply { setImageResource(R.drawable.l_chevron_down); setColorFilter(MiniUi.SUB) }, LinearLayout.LayoutParams(dp(20), dp(20)))
            }
            val shut = plan.isShut(name)
            (view.getChildAt(0) as IconText).apply { text = name.uppercase(); glyph = AppGroup.entries.firstOrNull { it.title == name }?.glyph ?: R.drawable.l_folder }
            view.getChildAt(1).rotation = if (shut) 0f else 180f
            view.contentDescription = name + if (shut) ", cerrado" else ""
            view.setOnClickListener { plan.flip(name); filter(search.text.toString()) }
            return view
        }

        private fun apps(list: List<*>, old: View?): View {
            val row = old as? LinearLayout ?: LinearLayout(this@HomeActivity).apply {
                repeat(4) {
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(dp(4), dp(10), dp(4), dp(8))
                        addView(NoticeIcon(context), LinearLayout.LayoutParams(dp(52), dp(52)))
                        addView(Ui.text(context, "", 12f).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(6) })
                    }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                }
            }
            for (i in 0 until 4) {
                val cell = row.getChildAt(i) as LinearLayout
                val app = list.getOrNull(i) as App?
                cell.visibility = if (app == null) View.INVISIBLE else View.VISIBLE
                if (app == null) continue
                (cell.getChildAt(0) as ImageView).setImageDrawable(if (prefs.iconsInList) icons.of(app, all) else app.icon)
                (cell.getChildAt(1) as TextView).text = app.label
                mark(app, cell.getChildAt(0) as NoticeIcon, cell)
                cell.setOnClickListener { open(app) }
                cell.setOnLongClickListener { appMenu(app); true }
            }
            return row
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
        /** Lugar de la tarjeta de misión: a qué altura queda y cuánto deja libre a cada lado. */
        var cardBottom = dp(12)
        var cardLeft = 0
        var cardRight = dp(76)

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
            val run = Tracker.current(context)
            if (run == null && (!prefs.showHud || missions.isEmpty())) return
            val right = width - cardLeft - cardRight
            val top = (height - bottomSpace - lift - cardBottom - dp(88)).toFloat()
            canvas.save()
            canvas.translate(cardLeft.toFloat(), 0f)
            if (run != null) painter.drawRun(canvas, run, right, top) else painter.drawCard(canvas, missions, places, prefs.lastFix(), right, top)
            canvas.restore()
            cardArea = RectF(cardLeft + dp(16).toFloat(), top, cardLeft + right - dp(16).toFloat(), top + dp(88))
        }

        /** Lo que depende de dónde está el reloj se acomoda cuando se sabe el tamaño de la pantalla. */
        override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) { post { showSide() } }

        fun hasCard() = Tracker.current(context) != null || prefs.showHud && missions.isNotEmpty()

        fun clockNow() = clock.area(prefs, width, height)
        fun clockSpot(): RectF? = RectF(clockArea).takeIf { !it.isEmpty }
        fun cardSpot(): RectF? = cardArea?.let(::RectF)

        private fun onCard(event: MotionEvent) = cardArea?.contains(event.x, event.y) == true
        private fun onClock(event: MotionEvent) = clockArea.contains(event.x, event.y)

        private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent) = onCard(event) || onClock(event) || clock.weatherSpot?.contains(event.x, event.y) == true
            override fun onSingleTapUp(event: MotionEvent): Boolean {
                if (onCard(event)) { if (Tracker.live != null) startActivity(Intent(context, RunActivity::class.java)) else openMissions() }
                else if (clock.weatherSpot?.contains(event.x, event.y) == true) WeatherSheet.show(this@HomeActivity)
                else if (onClock(event)) ClockActivity.start(this@HomeActivity)
                return true
            }
            override fun onLongPress(event: MotionEvent) {
                if (!onClock(event)) return
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                clockSettings()
            }
        })

        override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event) || event.action != MotionEvent.ACTION_DOWN
    }

    private fun clockSettings() = ClockSheet.show(this, switch = false) { hud.invalidate(); paintBars(); showSide() }

    // --- Recorrido ---

    private fun startTour(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_TOUR, false)) return
        intent.removeExtra(EXTRA_TOUR)
        // Recién abierta, las apps del costado y el mapa tardan un momento.
        handler.postDelayed({
            if (isDestroyed || tour != null) return@postDelayed
            tour = Tour(this, tourSteps(), ::endTour).also {
                root.addView(it, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                it.room(barTop, barBottom)
            }
        }, 900)
    }

    private fun endTour() {
        root.removeView(tour ?: return)
        tour = null
        unfold(false)
        closeDrawer()
    }

    private fun tourSteps(): List<TourStep> {
        fun inside(view: View) = Tour.area(root, view)
        /** El cajón se abre solo para los pasos que lo muestran. */
        fun drawer(open: Boolean): () -> Unit = { if (!open) closeDrawer() else if (drawer.visibility != View.VISIBLE) openDrawer() }
        return listOf(
            TourStep(R.drawable.l_map, "Tu mapa", "Movelo con un dedo y acercalo con dos. Tocá un negocio o una parada para ver qué es.", before = drawer(false)),
            TourStep(R.drawable.l_hand, "Mantené apretado el mapa", "Ahí guardás un lugar, y cambiás la cámara, el orden de las apps, los íconos y el reloj."),
            TourStep(R.drawable.l_clock, "La hora", "Tocala para tus alarmas. Mantenela apretada para cambiar el reloj. Debajo va el clima: tocalo para ver la semana.", { hud.clockSpot() }),
            TourStep(R.drawable.l_flag, "Tu próxima misión", "Las misiones son tus pendientes. Cuando tengas una aparece abajo: tocala para verlas todas.", { hud.cardSpot() }),
            TourStep(R.drawable.l_grid, "Tus apps", "Tocá para abrir. Mantené apretada una para moverla, sacarla o cambiarle el ícono.", { Tour.area(root, *Array(side.childCount) { side.getChildAt(it) }) }),
            TourStep(R.drawable.l_bus, "Cámara, subte y colectivos", "Con las perillas acercás e inclinás el mapa. El del subte muestra las líneas y el del colectivo busca por dónde pasa una.", { inside(tools) }, { closeDrawer(); unfold(true) }),
            TourStep(R.drawable.l_search, "Todas las apps", "Acá están todas, con buscador. Mantené apretada una para ponerla en el inicio.", { inside(drawerButton) }, drawer(false)),
            TourStep(R.drawable.l_house_cog, "Miniapps y Configuración", "Ficha, Entrenar, Misiones, Reloj y Notas son de Mapa Vivo. En Configuración cambiás el estilo y todo lo demás, y el tutorial completo está en sus Ajustes.", { inside(minis) }, drawer(true)),
        )
    }

    // --- Ciclo de vida ---

    /** El sistema avisa cada minuto y si se cambia la hora. */
    private val clockTick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { DayCycle.apply(context); Weather.refresh(context); if (LocalDate.now() != shownDay) refresh() else hud.invalidate() }
    }
    private var started = false
    /** Cambió la paleta: mapa, barras, reloj e íconos. También pasa con el inicio a la vista, al cambiar de momento del día. */
    private val restyle = Runnable {
        if (!styleChanged) return@Runnable
        styleChanged = false
        Skin.refresh(this)
        map?.setStyle(shops?.style(prefs.world))
        root.setBackgroundColor(look().color(Tint.GROUND))
        renewDrawer()
        weather.start()
        paintBars()
        showIcons()
        refresh()
    }
    private val steady = Runnable { HomeGuard.steady(this) }
    /** Con una salida en curso, la tarjeta cuenta los segundos. */
    private val runTick = object : Runnable {
        override fun run() { if (Tracker.live != null) { hud.invalidate(); handler.postDelayed(this, 1000) } }
    }

    /** Se tocó el botón de inicio estando ya en el inicio. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        endTour()
        closeDrawer()
        startTour(intent)
        if (!following) follow()
    }

    @Deprecated("La versión nueva exige AndroidX.")
    @Suppress("DEPRECATION", "MissingSuperCall")
    override fun onBackPressed() {
        // Desde el inicio no hay adónde volver.
        if (tour != null) endTour() else if (drawer.visibility == View.VISIBLE) closeDrawer() else if (!following) follow() else if (!HomeSetup.isDefault(this)) finish()
    }

    override fun onStart() {
        super.onStart()
        mapView?.onStart()
        started = true
        // Se estaba en los primeros pasos y el teléfono saltó para acá al elegir el inicio.
        if (Setup.goBack()) startActivity(Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        DayCycle.apply(this)
        restyle.run()
        paintBars()
        refresh()
        weather.start()
        Weather.watch(sky)
        Notices.wake(this)
        Notices.watch(notices)
        notices()
        Weather.refresh(this)
        if (following) map?.moveCamera(CameraUpdateFactory.newCameraPosition(camera()))
        registerReceiver(clockTick, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        stopLocation = LocationHelper.watch(this) { location ->
            prefs.saveFix(location.latitude, location.longitude)
            Fog.visit(this, location)?.let { Sfx.play(Cue.ZONE); toast("${it.text}: +${it.respect} de respeto") }
            refresh()
            Weather.refresh(this)
            if (following) map?.animateCamera(CameraUpdateFactory.newLatLng(LatLng(location.latitude, location.longitude)))
        }
        if (prefs.motion != Motion.QUIETO) compass.start()
        handler.postDelayed(steady, HomeGuard.STEADY_MS)
        if (Tracker.current(this) != null) handler.post(runTick)
        tour?.again()
    }

    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }

    override fun onStop() {
        started = false
        handler.removeCallbacks(steady)
        handler.removeCallbacks(runTick)
        HomeGuard.steady(this) // Llegó a irse por las buenas.
        Weather.unwatch(sky)
        Notices.unwatch(notices)
        weather.stop()
        compass.stop()
        stopLocation?.invoke()
        stopLocation = null
        unregisterReceiver(clockTick)
        closeDrawer()
        mapView?.onStop()
        super.onStop()
    }

    companion object {
        private const val PER_ROW = 6
        /** Lo que ocupa el panel de orden y tamaño. */
        private const val LIFT = 330
        /** Alto de la barra de música. */
        private const val MUSIC = 58
        private const val FOLD_MS = 8000L
        private const val EXTRA_TOUR = "recorrido"

        /** Abre el inicio, o su vista previa si el teléfono usa otro. Con [tour], empieza el recorrido. */
        fun open(context: Context, tour: Boolean = false) = context.startActivity(
            Intent(context, if (HomeSetup.isDefault(context)) HomeActivity::class.java else HomePreview::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_TOUR, tour))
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

/** El mismo inicio para verlo sin elegirlo: Android no lo ofrece como pantalla de inicio. */
class HomePreview : HomeActivity()
