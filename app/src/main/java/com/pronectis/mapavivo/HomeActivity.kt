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
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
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
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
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
    private lateinit var icons: AppIcons
    private lateinit var overlay: MapOverlay
    private lateinit var hud: Hud
    private lateinit var side: LinearLayout
    private lateinit var recenter: View
    private lateinit var drawer: LinearLayout
    private lateinit var search: EditText
    private lateinit var minis: LinearLayout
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
        val light = Color.luminance(look().color(Tint.GROUND)) > 0.35f && drawer.visibility != View.VISIBLE
        // Con letras claras, el reloj de arriba lleva un velo oscuro que pasa por debajo de la barra de estado.
        val veiled = prefs.clockPlace < 0.1f && Color.luminance(look().color(Tint.TEXT)) > 0.4f
        val icons = (if (light && !veiled) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0) or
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
        fun action(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
        box.addView(Ui.actions(this, listOf(
            action(R.drawable.l_pin, "Guardar", "Guardar este lugar") { PlaceSheet.show(this, point.latitude, point.longitude) { toast("Guardado: ${it.name}"); refresh() } },
            action(R.drawable.l_flag, "Misiones", "Misiones", ::openMissions),
            action(R.drawable.l_palette, "Íconos", "Íconos de las apps") { iconSettings() },
            action(R.drawable.l_clock, "Reloj", "Reloj") { clockSettings() },
            action(R.drawable.l_settings, "Ajustes", "Estilos y ajustes") { startActivity(Intent(this, SettingsActivity::class.java)) },
        )))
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
        if (key == Prefs.KEY_WORLD || key == Prefs.KEY_TWEAKS_REV) { styleChanged = true; if (started) handler.post(restyle) }
        if (key == Prefs.KEY_SIDE_APPS) showSide()
        if (key == Prefs.KEY_APP_ICONS || key == Prefs.KEY_ICON_STYLE || key?.startsWith(Prefs.KEY_ICON_BACK) == true || key?.startsWith(Prefs.KEY_ICON_INK) == true || key == Prefs.KEY_ICONS_LIST) showIcons()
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
        if (!apps.open(app)) toast("No se pudo abrir ${app.label}.")
    }

    private fun showSide() {
        side.removeAllViews()
        apps.side(all).forEach { app ->
            side.addView(ImageView(this).apply {
                setImageDrawable(icons.of(app, apps.side(all)).let { it.constantState?.newDrawable(resources) ?: it })
                contentDescription = app.label
                setPadding(dp(5), dp(3), dp(5), dp(3))
                setOnClickListener { open(app) }
                setOnLongClickListener { appMenu(app); true }
            }, LinearLayout.LayoutParams(dp(58), dp(54)))
        }
    }

    private fun showIcons() {
        icons.reset()
        showSide()
        grid.notifyDataSetChanged()
    }

    /** Fila de colores con "Auto" adelante. [scroll] guarda por dónde iba, para que no salte al repintar. */
    private fun tones(name: String, now: IconTone?, scroll: IntArray, picked: (IconTone?) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(Ui.text(context, name, 13f, Ui.MUTED, bold = true))
        val row = LinearLayout(context)
        fun ring(on: Boolean) = if (on) Color.WHITE else 0xFF50535E.toInt()
        row.addView(Ui.text(context, "Auto", 13f, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "$name automático"
            background = Ui.rounded(Ui.FIELD, dp(18).toFloat()).apply { setStroke(dp(if (now == null) 3 else 1), ring(now == null)) }
            setOnClickListener { picked(null) }
        }, LinearLayout.LayoutParams(dp(60), dp(36)).apply { marginEnd = dp(10) })
        IconTone.entries.forEach { tone ->
            row.addView(View(context).apply {
                background = Ui.rounded(tone.color(prefs.world), dp(18).toFloat()).apply { setStroke(dp(if (now == tone) 3 else 1), ring(now == tone)) }
                contentDescription = "$name ${tone.title}"
                setOnClickListener { picked(tone) }
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
        }
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
            setOnScrollChangeListener { _, x, _, _, _ -> scroll[0] = x }
            val x = scroll[0]
            post { scrollTo(x, 0) }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
    }

    /** Los cambios se ven al costado mientras el panel está abierto. */
    private fun iconSettings() = Ui.sheet(this, "Íconos de las apps", 0.5f, dim = false) { _, box ->
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val inkScroll = IntArray(1)
        val backScroll = IntArray(1)
        fun paint() {
            content.removeAllViews()
            // Un fondo elegido a mano le gana al del estilo, así que ninguno queda marcado.
            content.addView(Ui.chips(this, IconStyle.entries.map { it.title }, if (prefs.iconBack == null) prefs.iconStyle.ordinal else -1) {
                prefs.iconBack = null
                prefs.iconStyle = IconStyle.entries[it]
                paint()
            })
            fun styled() { if (prefs.iconStyle == IconStyle.ORIGINAL) prefs.iconStyle = IconStyle.MAPA }
            content.addView(tones("Color del ícono", prefs.iconInk, inkScroll) { prefs.iconInk = it; if (it != null) styled(); paint() },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16) })
            content.addView(tones("Color del fondo", prefs.iconBack, backScroll) { prefs.iconBack = it; if (it != null) styled(); paint() },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(14) })
        }
        paint()
        box.addView(content, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        box.addView(Switch(this).apply {
            text = "También en la lista de todas las apps"
            textSize = 16f
            setTextColor(Color.WHITE)
            minHeight = dp(56)
            isChecked = prefs.iconsInList
            setOnCheckedChangeListener { _, on -> prefs.iconsInList = on }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
        box.addView(Ui.text(this, "Los colores son solo para la paleta ${prefs.world.title}. Para cambiar un ícono solo, mantené apretada la app y tocá \"Ícono\".", 13f, Ui.MUTED))
    }

    /** Colores y dibujo para una app. Cada toque se aplica en el momento. */
    private fun iconPicker(app: App) {
        Ui.sheet(this, "Ícono de ${app.label}", 0.62f, dim = false) { _, box ->
            val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            box.addView(content, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            val inkScroll = IntArray(1)
            val backScroll = IntArray(1)
            fun paint() {
                content.removeAllViews()
                val now = icons.choice(app) ?: IconChoice()
                fun set(choice: IconChoice?) { icons.choose(app, choice); icons.reset(); paint() }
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
                content.addView(tones("Color del ícono", now.ink, inkScroll) { set(now.copy(ink = it, original = false)) },
                    LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16) })
                content.addView(tones("Color del fondo", now.tone, backScroll) { set(now.copy(tone = it, original = false)) },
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
            val place = LinearLayout(this)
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
                    val idle = 0xFF6A6D78.toInt()
                    list += Ui.Action(R.drawable.l_arrow_up, "Subir", color = if (at > 0) Color.WHITE else idle) { if (at > 0) move(at - 1) }
                    list += Ui.Action(R.drawable.l_arrow_down, "Bajar", color = if (at < now.size - 1) Color.WHITE else idle) { if (at < now.size - 1) move(at + 1) }
                    list += Ui.Action(R.drawable.l_minus, "Sacar", "Sacar del inicio") { dialog.dismiss(); apps.saveSide(now - now[at]) }
                }
                list += Ui.Action(R.drawable.l_palette, "Ícono", "Cambiar ícono") { dialog.dismiss(); iconPicker(app) }
                if (!app.isSystem) list += Ui.Action(R.drawable.l_trash, "Desinstalar", color = Ui.PINK) { dialog.dismiss(); apps.uninstall(app) }
                place.addView(Ui.actions(this, list), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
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
        minis = LinearLayout(context)
        MiniApp.entries.forEach { mini ->
            minis.addView(MiniUi.column(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(MiniUi.square(context, mini.glyph, 56), LinearLayout.LayoutParams(dp(56), dp(56)))
                addView(Ui.text(context, mini.title, 13f, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) })
                contentDescription = mini.title
                setOnClickListener { startActivity(mini.intent(context)) }
                setOnLongClickListener { all.firstOrNull { MiniApp.of(it) == mini }?.let(::appMenu); true }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
        repeat(4 - MiniApp.entries.size) { minis.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        addView(minis, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(18) })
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
            minis.visibility = if (query.isEmpty()) View.VISIBLE else View.GONE
            // Sin buscar, las miniapps ya están arriba.
            shown = if (query.isEmpty()) all.filter { MiniApp.of(it) == null } else all.filter { query in it.search }.sortedBy { !it.search.startsWith(query) }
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
            (cell.getChildAt(0) as ImageView).setImageDrawable(if (prefs.iconsInList) icons.of(app, all) else app.icon)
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
            val run = Tracker.current(context)
            if (run == null && (!prefs.showHud || missions.isEmpty())) return
            // Abajo a la izquierda, dejando lugar a la columna de apps.
            val right = width - dp(76)
            val top = height - bottomSpace - dp(12 + 88).toFloat()
            if (run != null) painter.drawRun(canvas, run, right, top) else painter.drawCard(canvas, missions, places, prefs.lastFix(), right, top)
            cardArea = RectF(dp(16).toFloat(), top, right - dp(16).toFloat(), top + dp(88))
        }

        private fun onCard(event: MotionEvent) = cardArea?.contains(event.x, event.y) == true
        private fun onClock(event: MotionEvent) = clockArea.contains(event.x, event.y)

        private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent) = onCard(event) || onClock(event)
            override fun onSingleTapUp(event: MotionEvent): Boolean {
                if (onCard(event)) { if (Tracker.live != null) startActivity(Intent(context, RunActivity::class.java)) else openMissions() }
                else if (onClock(event) && !ClockPainter.openAlarms(this@HomeActivity)) toast("No encontré la app de alarmas.")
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

    private fun clockSettings() = ClockSheet.show(this, switch = false) { hud.invalidate(); paintBars() }

    // --- Ciclo de vida ---

    /** El sistema avisa cada minuto y si se cambia la hora. */
    private val clockTick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { DayCycle.apply(context); hud.invalidate() }
    }
    private var started = false
    /** Cambió la paleta: mapa, barras, reloj e íconos. También pasa con el inicio a la vista, al cambiar de momento del día. */
    private val restyle = Runnable {
        if (!styleChanged) return@Runnable
        styleChanged = false
        map?.setStyle(MapRenderer.styleFor(this, prefs.world))
        root.setBackgroundColor(look().color(Tint.GROUND))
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
        started = true
        DayCycle.apply(this)
        restyle.run()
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
        if (Tracker.current(this) != null) handler.post(runTick)
    }

    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }

    override fun onStop() {
        started = false
        handler.removeCallbacks(steady)
        handler.removeCallbacks(runTick)
        HomeGuard.steady(this) // Llegó a irse por las buenas.
        compass.stop()
        stopLocation?.invoke()
        stopLocation = null
        unregisterReceiver(clockTick)
        closeDrawer()
        mapView?.onStop()
        super.onStop()
    }

    private companion object { const val PER_ROW = 6 }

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
