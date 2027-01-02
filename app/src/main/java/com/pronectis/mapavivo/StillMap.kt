package com.pronectis.mapavivo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceHolder
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.snapshotter.MapSnapshotter
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * El motor normal del fondo. MapLibre dibuja aparte un mapa más grande que la pantalla, y acá se lo mueve:
 * se mece con el celular, te sigue cuando caminás y se vuelve a pedir antes de quedarse corto.
 *
 * No usa un MapView: ese espera a su hilo de dibujo desde el hilo principal, y con el fondo tapado o a medio
 * abrir eso congelaba también la app. Lugares, posición y tarjeta se dibujan encima en cada cuadro, siempre derechos.
 */
class StillMap(
    private val context: Context, private val holder: SurfaceHolder,
    private val width: Int, private val height: Int, private val showCredit: Boolean,
) : SharedPreferences.OnSharedPreferenceChangeListener {
    private val prefs = Prefs(context)
    private val handler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val painter = PinPainter(context)
    private val clock = ClockPainter(context)
    private val weather = WeatherPainter(context)
    private val sky = { draw(); wake() }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val point = FloatArray(2)
    private val sway = Sway()
    private val compass = Compass(context) { wake() }

    /** El mapa ya dibujado, con los lugares ubicados en él y la zona que muestra. */
    private class Sheet(val image: Bitmap, val pins: List<Pin>, val lat: Double, val lon: Double, val zoom: Double, val tilt: Double, val bearing: Double,
                        val render: RenderResult)

    private var sheet: Sheet? = null
    private var loading: MapSnapshotter? = null
    private var stopLocation: (() -> Unit)? = null
    private var running = false
    private var ticking = false
    private var page = 0.5f

    // Tu posición respecto del centro del mapa, en píxeles: la que se ve y la real.
    private var walkX = 0f
    private var walkY = 0f
    private var here: Pair<Double, Double>? = null
    private var ground = 0
    private lateinit var look: Look
    private var accent = 0
    private var places: List<Place> = emptyList()
    private var missions: List<Mission> = emptyList()
    private var entryStart = 0L
    private var pingStart = 0L

    /** El negocio que se tocó y dónde quedó dibujada su ficha. */
    private var picked: Shop? = null
    private var card: RectF? = null
    private var taps = 0
    private var clockShown: RectF? = null

    init {
        MissionStore.migrate(context)
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        refresh()
        draw()
    }

    // --- Encendido ---

    fun start() {
        if (running) return
        running = true
        sway.reset()
        if (prefs.motion != Motion.QUIETO) compass.start()
        stopLocation = LocationHelper.watch(context) { location ->
            prefs.saveFix(location.latitude, location.longitude)
            Fog.visit(context, location)
            here = location.latitude to location.longitude
            Weather.refresh(context)
            missions = MissionStore.sorted(missions, places, here)
            if (needsSheet()) load()
            wake()
        }
        context.registerReceiver(clockChanges, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        DayCycle.apply(context)
        Weather.watch(sky)
        Weather.refresh(context)
        entryStart = SystemClock.uptimeMillis()
        pingStart = entryStart + ENTRY_MS
        handler.postDelayed(ping, ENTRY_MS)
        refresh()
        if (needsSheet() || fogTurn != Fog.turn) load()
        wake()
    }

    /** Hasta dónde llega lo destapado en el mapa dibujado. */
    private var fogTurn = 0

    fun stop() {
        if (!running) return
        running = false
        ticking = false
        context.unregisterReceiver(clockChanges)
        Weather.unwatch(sky)
        compass.stop()
        stopLocation?.invoke()
        stopLocation = null
        handler.removeCallbacks(tick)
        handler.removeCallbacks(ping)
        handler.removeCallbacks(unpick)
        taps++ // Lo que se esté buscando ya no interesa.
        picked = null
    }

    fun destroy() {
        stop()
        loading?.cancel()
        loading = null
        handler.removeCallbacksAndMessages(null)
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        sheet = null
    }

    fun setPage(offset: Float) {
        if (page == offset) return
        page = offset
        draw()
    }

    // --- Toques: el inicio avisa cuando se toca una parte vacía ---

    /** Toque en la pantalla de inicio: elige un negocio, abre su ficha en Google Maps o la cierra. */
    fun tap(x: Float, y: Float) {
        val sheet = sheet ?: return
        val shop = picked
        if (shop != null && card?.contains(x, y) == true) {
            WallLog.add(context, "fondo: abro Google Maps, ${if (shop.openInGoogleMaps(context)) "pedido" else "falló"}")
            return
        }
        pick(null)
        if (clock.weatherSpot?.contains(x, y) == true && clockShown != null) {
            try { context.startActivity(Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(SettingsActivity.EXTRA_PANEL, SettingsActivity.WEATHER)) }
            catch (_: RuntimeException) { }
            return
        }
        if (clockShown?.contains(x, y) == true) { try { ClockActivity.start(context) } catch (_: RuntimeException) { }; return }
        painter.pinAt(x, y)?.let { pin ->
            try { context.startActivity(Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(SettingsActivity.EXTRA_PIN, pin.key)) }
            catch (_: RuntimeException) { }
            return
        }
        if (!tappable(sheet)) return
        val inverse = Matrix()
        if (!matrix.invert(inverse)) return
        val at = floatArrayOf(x, y)
        inverse.mapPoints(at)
        val spot = sheet.render.at(at[0], at[1], LatLng(sheet.lat, sheet.lon))
        val turn = ++taps
        ShopFinder.near(context, spot.latitude, spot.longitude) { shops ->
            if (turn != taps || this.sheet !== sheet || shops == null) return@near
            val near = Near.of(context, sheet.lat, sheet.lon, sheet.zoom)
            val close = shops.filter { it.subclass in types() && near?.has(it) != false }.map { it to sheet.render.pixel(it.lat, it.lon) }
                .filter { (_, p) -> hypot(p.x - at[0], p.y - at[1]) < TAP_DP * density }
            // Si dos se pisan, se ve el más importante: gana salvo que el toque esté claramente sobre el otro.
            pick(close.minByOrNull { (shop, p) -> hypot(p.x - at[0], p.y - at[1]) / density + shop.rank * RANK_DP }?.first)
        }
    }

    /** Los rubros que están a la vista. */
    private fun types() = prefs.shopGroups().flatMap { g -> g.kinds.flatMap { it.types } }.toSet() - prefs.hiddenOnWallpaper()

    private fun tappable(sheet: Sheet) = sheet.zoom >= ShopGroup.MIN_ZOOM && look.shows(Part.SHOPS)

    private val unpick = Runnable { pick(null) }

    private fun pick(shop: Shop?) {
        handler.removeCallbacks(unpick)
        if (shop == null && picked == null) return
        picked = shop
        if (shop != null) handler.postDelayed(unpick, CARD_MS)
        draw()
    }

    // --- Mapa ---

    private fun center() = here ?: (Prefs.DEFAULT_LAT to Prefs.DEFAULT_LON)

    /** Falta el mapa, o te alejaste tanto del centro que pronto se vería el borde. */
    private fun needsSheet(): Boolean {
        val sheet = sheet ?: return true
        val (x, y) = offset(sheet)
        return abs(x) > WALK_DP * density || abs(y) > WALK_DP * density
    }

    private fun load() {
        if (loading != null) return
        val (lat, lon) = center()
        val zoom = prefs.zoom
        val tilt = prefs.tilt
        val bearing = prefs.bearing.toDouble()
        fogTurn = Fog.turn
        loading = MapRenderer.render(context, prefs.world, lat, lon, zoom, tilt, bearing,
            (width * WIDER).toInt(), (height * TALLER).toInt(), Pin.of(context), prefs.hiddenOnWallpaper()) { result ->
            loading = null
            if (result == null) {
                // Sin conexión: se reintenta de a poco mientras se vea el fondo.
                handler.removeCallbacks(retry)
                if (running) handler.postDelayed(retry, RETRY_MS)
                return@render
            }
            sheet?.let { old -> // El cambio de hoja no se nota: se arranca desde donde se estaba viendo.
                val (oldX, oldY) = offset(old)
                walkX -= oldX
                walkY -= oldY
            }
            val fresh = Sheet(result.bitmap, result.pins, lat, lon, zoom.toDouble(), tilt, bearing, result)
            val (x, y) = offset(fresh)
            walkX += x
            walkY += y
            if (sheet == null || abs(walkX - x) > width / 4f || abs(walkY - y) > height / 4f) { walkX = x; walkY = y }
            sheet = fresh
            // Se deja lista la lista de negocios, así el primer toque responde en el momento.
            if (!showCredit && tappable(fresh)) ShopFinder.near(context, lat, lon) { }
            draw()
            wake()
        }
    }

    private val retry = Runnable { if (running && sheet == null) load() }
    private val reload = Runnable { loading?.cancel(); loading = null; load() }

    /** Dónde estás respecto del centro de [sheet], en píxeles de su imagen. */
    private fun offset(sheet: Sheet): Pair<Float, Float> {
        val (lat, lon) = center()
        val world = 512.0 * 2.0.pow(sheet.zoom) * density.coerceIn(1f, 3f)
        fun north(degrees: Double) = ln(tan(PI / 4 + Math.toRadians(degrees) / 2)) / (2 * PI)
        val south = -(north(lat) - north(sheet.lat)) * world
        val east = (lon - sheet.lon) / 360.0 * world
        val turn = Math.toRadians(sheet.bearing)
        // Inclinado, lo que está adelante se ve más corto.
        return (east * cos(turn) + south * sin(turn)).toFloat() to ((south * cos(turn) - east * sin(turn)) * cos(Math.toRadians(sheet.tilt))).toFloat()
    }

    private fun refresh() {
        look = Look.of(context, prefs.world)
        ground = look.color(Tint.GROUND)
        accent = look.color(Tint.ME)
        here = prefs.lastFix()
        places = PlaceStore.all(context)
        missions = MissionStore.sorted(MissionStore.open(context), places, here)
    }

    // --- Movimiento: solo se dibuja cuando algo cambió ---

    private fun wake() {
        if (ticking || !running) return
        ticking = true
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            ticking = false
            if (!running) return
            val now = SystemClock.uptimeMillis()
            val swaying = prefs.motion != Motion.QUIETO && sway.step(compass.heading ?: 0f, compass.roll, compass.pitch, now)
            val (x, y) = sheet?.let { offset(it) } ?: (0f to 0f)
            val walking = abs(x - walkX) > 0.5f || abs(y - walkY) > 0.5f
            if (walking) { walkX += (x - walkX) * 0.12f; walkY += (y - walkY) * 0.12f }
            val entering = now - entryStart < ENTRY_MS + FRAME_MS
            val raining = prefs.motion != Motion.QUIETO && now - entryStart < WeatherPainter.SHOW_MS + WeatherPainter.FADE_MS + FRAME_MS && WeatherPainter.sky(context, prefs) != null
            if (!swaying && !walking && !entering && !raining) return
            draw()
            ticking = true
            handler.postDelayed(this, FRAME_MS)
        }
    }

    /** El sistema avisa cada minuto, si se cambia la hora y al desbloquear. */
    private val clockChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Weather.refresh(context)
            DayCycle.apply(context) // Si cambia, vuelve a dibujar solo por el aviso de los ajustes.
            val day = LocalDate.now()
            if (day != shownDay) { shownDay = day; refresh(); handler.post(reload) } else if (prefs.clock) draw()
        }
    }
    private var shownDay = LocalDate.now()

    /** Onda de radar sobre tu posición, cada tantos segundos. */
    private val ping = object : Runnable {
        override fun run() {
            if (!running || prefs.motion == Motion.QUIETO) return
            draw()
            val now = SystemClock.uptimeMillis()
            if (now - pingStart < PING_MS) {
                handler.postDelayed(this, PING_FRAME_MS)
            } else {
                pingStart = now + PING_EVERY_MS
                handler.postAtTime(this, pingStart)
            }
        }
    }

    private fun draw() {
        val canvas = try { holder.lockHardwareCanvas() } catch (_: Exception) { null } ?: return
        try {
            canvas.drawColor(ground)
            sheet?.let { drawSheet(canvas, it) }
            // En el bloqueo no va: ya tiene su propio reloj.
            val clockArea = if (prefs.clock && (showCredit || !ClockPainter.locked(context))) clock.area(prefs, width, height) else null
            val top = painter.cardTop(height, clockArea)
            if (clockArea != null) clock.draw(canvas, prefs, look, width, height)
            clockShown = clockArea
            val shop = picked
            card = if (shop != null) painter.drawShop(canvas, shop, here, width, top) else null
            if (shop == null && prefs.showHud) painter.drawCard(canvas, missions, places, here, width, top)
            if (showCredit) painter.drawAttribution(canvas, height)
        } finally {
            try { holder.unlockCanvasAndPost(canvas) } catch (_: Exception) { }
        }
    }

    private fun drawSheet(canvas: Canvas, sheet: Sheet) {
        val now = SystemClock.uptimeMillis()
        val left = 1f - ((now - entryStart) / ENTRY_MS.toFloat()).coerceIn(0f, 1f)
        val scale = 1f + ENTRY_ZOOM * left * left * left
        val pageShift = if (prefs.parallax) (0.5f - page) * PAGE_DP * density else 0f
        val meX = width / 2f + pageShift + sway.side * SIDE_DP * density
        val meY = height / 2f + sway.lean * LEAN_DP * density
        matrix.setTranslate(-sheet.image.width / 2f - walkX, -sheet.image.height / 2f - walkY)
        matrix.postRotate(-sway.turn * TURN)
        matrix.postScale(scale, scale)
        matrix.postTranslate(meX, meY)
        canvas.drawBitmap(sheet.image, matrix, smooth)
        WeatherPainter.sky(context, prefs)?.let { (sky, amount) ->
            val still = prefs.motion == Motion.QUIETO || !running
            weather.draw(canvas, look, sky, amount, prefs.weatherForce, if (still) 0 else now - entryStart, !still, width, height)
        }
        painter.drawPins(canvas, sheet.pins.map { pin ->
            point[0] = pin.x
            point[1] = pin.y
            matrix.mapPoints(point)
            pin.copy(x = point[0], y = point[1])
        }, 0f, 0f, 1f, width, height)
        picked?.let { shop ->
            val p = sheet.render.pixel(shop.lat, shop.lon)
            point[0] = p.x
            point[1] = p.y
            matrix.mapPoints(point)
            painter.drawPicked(canvas, point[0], point[1], ShopGroup.iconScale(sheet.zoom))
        }
        if (here == null) return
        val wave = (now - pingStart) / PING_MS.toFloat()
        if (running && prefs.motion != Motion.QUIETO && wave in 0f..1f) painter.drawPing(canvas, meX, meY, accent, wave)
        painter.drawMarker(canvas, meX, meY, accent, compass.heading?.let { it - sway.turn * TURN - sheet.bearing.toFloat() })
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key?.startsWith(Prefs.KEY_CLOCK_INK) == true) { draw(); return }
        when (key) {
            Prefs.KEY_MOTION -> {
                sway.reset()
                handler.removeCallbacks(ping)
                if (prefs.motion == Motion.QUIETO) compass.stop() else if (running) {
                    compass.start()
                    pingStart = SystemClock.uptimeMillis()
                    handler.post(ping)
                }
                draw()
            }
            Prefs.KEY_WEATHER, Prefs.KEY_WEATHER_CLOCK, Prefs.KEY_WEATHER_MAP, Prefs.KEY_WEATHER_FORCE,
            Prefs.KEY_SHOW_HUD, Prefs.KEY_PARALLAX, Prefs.KEY_CLOCK, Prefs.KEY_CLOCK_STYLE, Prefs.KEY_CLOCK_SIDE, Prefs.KEY_CLOCK_WEEK, Prefs.KEY_CLOCK_SIZE, Prefs.KEY_CLOCK_PLACE -> draw()
            Prefs.KEY_WORLD, Prefs.KEY_TWEAKS_REV, Prefs.KEY_ZOOM, Prefs.KEY_BEARING, Prefs.KEY_TILT, Prefs.KEY_TILT_AMOUNT, Prefs.KEY_WALL_BUS, Prefs.KEY_TRANSIT_REV, Prefs.KEY_PLACES_REV, Prefs.KEY_MISSIONS_REV,
            Prefs.KEY_SHOW_PLACES -> {
                refresh()
                handler.removeCallbacks(reload)
                handler.postDelayed(reload, 300)
            }
        }
    }

    private companion object {
        /** Cuánto más grande que la pantalla es el mapa, para poder moverlo sin que se vea el borde. */
        const val WIDER = 1.75f
        const val TALLER = 1.28f
        /** Parte del giro de [Sway] que se usa: con la imagen entera girando, el máximo se siente mucho. */
        const val TURN = 0.55f
        const val SIDE_DP = 40f
        const val LEAN_DP = 30f
        const val PAGE_DP = 70f
        const val WALK_DP = 32f
        const val FRAME_MS = 33L
        const val ENTRY_MS = 900L
        const val ENTRY_ZOOM = 0.22f
        const val PING_MS = 1300L
        const val PING_EVERY_MS = 6000L
        const val PING_FRAME_MS = 40L
        const val RETRY_MS = 8000L
        const val TAP_DP = 24f
        /** Cuánto pesa la importancia de un negocio frente a la distancia al toque. */
        const val RANK_DP = 0.1f
        const val CARD_MS = 15_000L
    }
}
