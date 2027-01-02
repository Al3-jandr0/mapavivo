package com.pronectis.mapavivo

import android.app.Activity
import android.graphics.Color
import android.graphics.RectF
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.Switch
import android.widget.TextView
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.geojson.Point
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Subte y colectivos de una pantalla con mapa: prender el subte, buscar una línea y ver por dónde pasa.
 * [refresh] repinta las marcas propias y [moved] avisa que el mapa dejó de seguir a la persona.
 */
class TransitSheet(private val activity: Activity, private val view: ShopView, private val refresh: () -> Unit, private val moved: () -> Unit) {
    private val prefs = Prefs(activity)
    private val map get() = view.map
    private fun dp(value: Int) = Ui.dp(activity, value)

    // --- Subte ---

    /** Prende o apaga el subte, sin mover el mapa. Si desde acá no se ve ninguna estación lo avisa, para que no parezca que no anduvo. */
    fun toggle(on: Boolean = !prefs.subte) {
        prefs.subte = on
        view.transit()
        if (on) {
            val seen = map.projection.visibleRegion.latLngBounds
            val stops = Transit.subte(activity).flatMap { it.stops }
            if (stops.none { seen.contains(LatLng(it.lat, it.lon)) }) Toast.makeText(activity, "Subte prendido. Cerca de acá no hay estaciones.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun lineSheet(line: Subte) {
        if (!prefs.subte) { prefs.subte = true; view.transit() }
        fit(line.ways.flatten(), SHEET)
        Ui.sheet(activity, line.title, SHEET.toFloat(), dim = false, beside = true, head = head(line)) { dialog, box ->
            line.stops.forEach { stop ->
                box.addView(row(stop.name, "", ImageView(activity).apply { setImageBitmap(Transit.badge(activity, line, 20f)) }) {
                    dialog.dismiss()
                    moved()
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(stop.lat, stop.lon), 15.5))
                })
            }
        }
    }

    private fun head(line: Subte) = MiniUi.row(activity).apply {
        addView(ImageView(activity).apply { setImageBitmap(Transit.badge(activity, line, 44f)) }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(14) })
        addView(MiniUi.column(activity).apply {
            addView(Ui.text(activity, line.title, 20f, bold = true))
            addView(Ui.text(activity, line.name, 14f, Ui.MUTED))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
    }

    /** La estación tocada, como cualquier otro lugar del mapa. */
    fun station(point: LatLng): Shop? {
        if (!prefs.subte) return null
        val at = map.projection.toScreenLocation(point)
        val reach = dp(18)
        val (feature, spot) = map.queryRenderedFeatures(RectF(at.x - reach, at.y - reach, at.x + reach, at.y + reach), *Transit.stationLayers)
            .mapNotNull { f -> (f.geometry() as? Point)?.let { f to it } }
            .minByOrNull { (_, p) -> map.projection.toScreenLocation(LatLng(p.latitude(), p.longitude())).let { hypot(it.x - at.x, it.y - at.y) } }
            ?: return null
        val line = feature.getStringProperty("linea")
        return Shop("${feature.getStringProperty("nombre")} (${if (line.length == 1) "línea $line" else line})", "subway", spot.latitude(), spot.longitude())
    }

    // --- Colectivos ---

    /** La línea puesta en el mapa o, si no hay, el buscador. */
    fun open() {
        val (id, branch) = prefs.bus ?: return search()
        thread {
            val line = Transit.buses(activity).line(id)
            activity.runOnUiThread { if (!activity.isDestroyed) if (line == null) search() else lineSheet(line, branch) }
        }
    }

    fun search(start: String = "") {
        val at = map.cameraPosition.target
        Ui.sheet(activity, "Subte y colectivos", 0.72f, dim = true) { dialog, box ->
            box.addView(Switch(activity).skin().apply {
                text = "Recorridos del subte"
                Ui.lead(this, text)
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = dp(50)
                isChecked = prefs.subte
                setOnCheckedChangeListener { _, on -> toggle(on) }
            }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            box.addView(LinearLayout(activity).apply {
                Transit.subte(activity).forEach { line ->
                    addView(ImageView(activity).apply {
                        setImageBitmap(Transit.badge(activity, line, 32f))
                        scaleType = ImageView.ScaleType.CENTER
                        background = Ui.pressable(Color.TRANSPARENT, dp(22).toFloat())
                        contentDescription = line.title
                        isFocusable = true
                        setOnClickListener { dialog.dismiss(); lineSheet(line) }
                    }, LinearLayout.LayoutParams(0, dp(44), 1f))
                }
            })
            val list = MiniUi.column(activity)
            var net: BusNet? = null
            fun paint(text: String) {
                val all = net ?: return
                list.removeAllViews()
                val near = if (text.isBlank() && at != null) all.near(at.latitude, at.longitude, NEAR) else emptyList()
                val found = if (text.isBlank()) near.map { it.line } else all.find(text)
                val note = when {
                    text.isBlank() && near.isNotEmpty() -> "Cerca de donde está el mapa"
                    text.isBlank() -> "Escribí el número de la línea o un lugar al que vaya."
                    found.isEmpty() -> if (text.any(Char::isDigit)) "No encontré esa línea. Puede que ya no circule." else "No encontré líneas que nombren ese lugar."
                    else -> ""
                }
                if (note.isNotEmpty()) list.addView(Ui.iconText(activity, note, 13f, Ui.MUTED).apply { setPadding(0, dp(12), 0, dp(4)) })
                found.take(MOST).forEachIndexed { i, line ->
                    val far = near.getOrNull(i)?.let { "Para a ${PinPainter.formatDistance(it.meters)} · " }.orEmpty()
                    list.addView(row(line.title, far + line.detail, badge(activity, line.badge)) { dialog.dismiss(); choose(line) })
                }
                if (found.size > MOST) list.addView(Ui.text(activity, "Y ${found.size - MOST} más: escribí el número completo.", 13f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
                list.addView(Ui.text(activity, "$CREDIT", 11f, Ui.MUTED).apply { setPadding(0, dp(12), 0, 0) })
            }
            val field = Ui.field(activity, "Buscar línea o lugar").apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setText(start)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: Editable) = paint(s.toString())
                })
            }
            box.addView(field, MiniUi.below(activity, 10))
            box.addView(list)
            list.addView(Ui.text(activity, "Cargando las líneas…", 13f, Ui.MUTED).apply { setPadding(0, dp(12), 0, 0) })
            thread {
                val all = Transit.buses(activity)
                activity.runOnUiThread { if (!activity.isDestroyed) { net = all; paint(field.text.toString()) } }
            }
        }.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
    }

    /** Pone la línea entera en el mapa y muestra sus ramales. */
    fun choose(line: BusNet.Line) { draw(line, Transit.ALL); lineSheet(line, Transit.ALL) }

    private fun draw(line: BusNet.Line, branch: Int) {
        Transit.show(activity, line, branch)
        view.transit()
        frame(line, branch)
    }

    private fun frame(line: BusNet.Line, branch: Int) {
        val (south, west, north, east) = line.bounds(branch)?.toList() ?: return
        fit(listOf(south to west, north to east), SHEET)
    }

    private fun lineSheet(line: BusNet.Line, start: Int) {
        val me = prefs.lastFix() ?: map.cameraPosition.target?.let { it.latitude to it.longitude }
        Ui.sheet(activity, line.title, SHEET.toFloat(), dim = false, beside = true, head = MiniUi.row(activity).apply {
            addView(badge(activity, line.badge, 20f))
            addView(Ui.text(activity, line.title, 20f, bold = true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
        }) { dialog, box ->
            var branch = start
            val body = MiniUi.column(activity)
            fun paint() {
                body.removeAllViews()
                val stop = me?.let { net(line, branch, it) }
                body.addView(Ui.actions(activity, listOfNotNull(
                    Ui.Action(R.drawable.l_maximize, "Entera", "Ver el recorrido entero") { frame(line, branch) },
                    stop?.let { Ui.Action(R.drawable.l_navigation, "Parada", "Ir a la parada más cercana") {
                        moved()
                        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lon), 16.5))
                    } },
                    Ui.Action(R.drawable.l_search, "Otra", "Buscar otra línea") { dialog.dismiss(); search() },
                    Ui.Action(R.drawable.l_x, "Quitar", "Quitar del mapa") { dialog.dismiss(); Transit.show(activity, null); view.transit() },
                )))
                if (stop != null && stop.meters < FAR) body.addView(Ui.iconText(activity, "Parada más cercana a ${PinPainter.formatDistance(stop.meters)}", 14f, Ui.MUTED).apply { setPadding(0, dp(12), 0, dp(2)) })
                if (line.branches.size > 1) (-1 until line.branches.size).forEach { i ->
                    val name = if (i < 0) "Todos los ramales" else line.branches[i].name
                    body.addView(row(name, "", ImageView(activity).apply { setImageResource(if (i == branch) R.drawable.l_circle_check else R.drawable.l_route); setColorFilter(if (i == branch) Ui.PINK else Ui.MUTED) }) {
                        branch = i
                        draw(line, i)
                        paint()
                    })
                } else body.addView(Ui.text(activity, line.detail, 15f).apply { setPadding(0, dp(12), 0, 0) })
            }
            box.addView(body)
            paint()
        }
    }

    /** Solo se llama con la red ya leída. */
    private fun net(line: BusNet.Line, branch: Int, me: Pair<Double, Double>) = Transit.buses(activity).stopOf(line, branch, me.first, me.second)

    // --- Piezas ---

    /**
     * Encuadra esos puntos en lo que queda del mapa entre el reloj y el panel, que tapa [covered] del alto. Se calcula acá
     * porque los márgenes de newLatLngBounds quedan puestos en el mapa, y después todo lo que se centra sale corrido.
     */
    private fun fit(spots: List<Pair<Double, Double>>, covered: Double) {
        if (spots.isEmpty()) return
        val density = activity.resources.displayMetrics.density
        val home = activity is Home
        val top = if (home) 150.0 else 90.0
        val bottom = map.height / density * covered + 110
        val wide = map.width / density - if (home) 120.0 else 72.0
        val high = (map.height / density - top - bottom).coerceAtLeast(120.0)
        // Mercator, con el mundo entero de 0 a 1.
        fun y(lat: Double) = (1 - ln(tan(Math.toRadians(lat)) + 1 / cos(Math.toRadians(lat))) / PI) / 2
        val west = spots.minOf { it.second }
        val east = spots.maxOf { it.second }
        val north = y(spots.maxOf { it.first })
        val south = y(spots.minOf { it.first })
        val zoom = minOf(log2(wide / (512 * ((east - west) / 360).coerceAtLeast(1e-6))), log2(high / (512 * (south - north).coerceAtLeast(1e-6)))).coerceIn(8.5, 15.5)
        val world = 512 * 2.0.pow(zoom)
        val middle = (north + south) / 2 + (bottom - top) / 2 / world
        // Las apps del inicio ocupan un costado: el dibujo se corre hacia el otro.
        val side = if (home) (activity as Home).room.let { (it.right - it.left) / density / 4 / world * 360 } else 0.0
        moved()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(Math.toDegrees(atan(sinh(PI * (1 - 2 * middle)))), (west + east) / 2 + side)).zoom(zoom).tilt(0.0).bearing(0.0).build()), 900)
    }

    private fun row(name: String, detail: String, lead: View, tap: () -> Unit) = MiniUi.row(activity).apply {
        setPadding(0, dp(8), 0, dp(8))
        minimumHeight = dp(46)
        background = Ui.pressable(Color.TRANSPARENT, 0f)
        isFocusable = true
        addView(LinearLayout(activity).apply { gravity = Gravity.CENTER; addView(lead, if (lead is TextView) LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP) else LinearLayout.LayoutParams(dp(22), dp(22))) },
            LinearLayout.LayoutParams(if (lead is TextView) dp(58) else dp(36), Ui.WRAP))
        addView(MiniUi.column(activity).apply {
            addView(Ui.text(activity, name, 15f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            if (detail.isNotEmpty()) addView(Ui.text(activity, detail, 13f, Ui.MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        setOnClickListener { tap() }
    }

    companion object {
        const val CREDIT = "Colectivos: © OpenStreetMap, enero de 2027. Subte: Buenos Aires Data (CC BY 2.5 AR)"
        private const val SHEET = 0.42
        private const val NEAR = 500f
        private const val FAR = 20_000f
        private const val MOST = 40

        /** El número como en el cartel del colectivo. */
        private fun badge(activity: Activity, number: String, sp: Float = 15f) = MiniUi.title(activity, number, sp, Ui.DARK).apply {
            gravity = Gravity.CENTER
            minWidth = Ui.dp(activity, 46)
            maxLines = 1
            background = Ui.rounded(Ui.PINK, Ui.dp(activity, 9).toFloat())
            setPadding(Ui.dp(activity, 7), Ui.dp(activity, 3), Ui.dp(activity, 7), Ui.dp(activity, 4))
        }

        /** Las líneas que paran en ese punto, para la ficha de una parada o estación. Queda vacío si no hay ninguna. */
        fun passing(activity: Activity, lat: Double, lon: Double, pick: (BusNet.Line) -> Unit): View = MiniUi.column(activity).apply {
            thread {
                val found = Transit.buses(activity).near(lat, lon, STOP)
                activity.runOnUiThread {
                    if (activity.isDestroyed || found.isEmpty()) return@runOnUiThread
                    addView(Ui.iconText(activity, "Colectivos que paran cerca", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(activity, 14), 0, Ui.dp(activity, 8)) })
                    addView(Ui.chips(activity, found.map { it.line.number }, -1) { pick(found[it].line) })
                }
            }
        }

        private const val STOP = 90f
    }
}
