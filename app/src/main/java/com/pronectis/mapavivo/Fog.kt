package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Color
import android.location.Location
import android.os.SystemClock
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.Base64
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Lo que ya se destapó, en secciones: hexágonos fijos de unos 500 metros que cubren todo el mapa. Pisar una la destapa entera.
 * Cada una se nombra por su columna y su fila; las filas impares van corridas media sección.
 */
class FogSections {
    private val open = HashSet<Long>()
    val size get() = open.size

    fun has(q: Int, r: Int) = key(q, r) in open

    /** Destapa la sección de un punto. Devuelve si era nueva. */
    fun reveal(lat: Double, lon: Double) = open.add(at(lat, lon))

    /** Destapa todas las que tienen el centro a menos de [meters], y siempre la del punto. */
    fun reveal(lat: Double, lon: Double, meters: Double) { reveal(lat, lon); around(lat, lon, meters) { open += it } }

    fun cover(lat: Double, lon: Double, meters: Double = 0.0) { open -= at(lat, lon); around(lat, lon, meters) { open -= it } }

    fun toggle(lat: Double, lon: Double) { val key = at(lat, lon); if (!open.remove(key)) open += key }

    /** Destapa todo un rectángulo del mapa. */
    fun fill(north: Double, west: Double, south: Double, east: Double) =
        inside(longitudeUnits(west), latitudeUnits(north), longitudeUnits(east), latitudeUnits(south)) { q, r -> open += key(q, r) }

    fun copy() = FogSections().also { it.open += open }

    /** Qué parte está destapada a [meters] a la redonda, de 0 a 1. */
    fun share(lat: Double, lon: Double, meters: Double): Float {
        var all = 0
        var known = 0
        around(lat, lon, meters) { all++; if (it in open) known++ }
        return if (all == 0) 0f else known / all.toFloat()
    }

    /** Superficie destapada, en km². */
    fun area(): Double = open.sumOf { key -> (SIDE * cos(Math.toRadians(latitude(row(key) * 3.0)))).let { 1.5 * sqrt(3.0) * it * it } / 1e6 }

    private inline fun around(lat: Double, lon: Double, meters: Double, each: (Long) -> Unit) {
        val x = longitudeUnits(lon)
        val y = latitudeUnits(lat)
        val reach = meters / cos(Math.toRadians(lat)) / SIDE
        inside(x - reach / HALF, y - reach * 2, x + reach / HALF, y + reach * 2) { q, r ->
            val dx = (2 * q + (r and 1) - x) * HALF
            val dy = (3 * r - y) / 2
            if (dx * dx + dy * dy <= reach * reach) each(key(q, r))
        }
    }

    // --- Dibujo ---

    /** El contorno de lo destapado, en medias secciones. Lo que va en el sentido del reloj es un hueco en la niebla; al revés, una isla tapada. */
    fun loops(): List<IntArray> {
        // En cada esquina se tocan tres secciones, así que de ahí sale un borde o ninguno.
        val next = HashMap<Long, Long>()
        for (key in open) {
            val q = column(key)
            val r = row(key)
            val odd = r and 1
            val x = 2 * q + odd
            for (i in 0 until 6) {
                val side = if (NEXT_R[i] == 0) NEXT_Q[i] else NEXT_Q[i] + odd
                if (has(q + side, r + NEXT_R[i])) continue
                val to = (i + 1) % 6
                next[key(x + CORNER_X[i], 3 * r + CORNER_Y[i])] = key(x + CORNER_X[to], 3 * r + CORNER_Y[to])
            }
        }
        val loops = mutableListOf<IntArray>()
        while (next.isNotEmpty()) {
            val start = next.keys.first()
            val points = ArrayList<Int>()
            var spot = start
            while (true) {
                val to = next.remove(spot) ?: break
                points += column(spot)
                points += row(spot)
                spot = to
            }
            loops += points.toIntArray()
        }
        return loops
    }

    /** El mundo tapado menos lo destapado, y el borde aparte. */
    fun geoJson(): String {
        val (holes, islands) = loops().partition { area(it) > 0 }
        fun ring(loop: IntArray) = buildString(loop.size * 11) {
            append('[')
            for (i in 0..loop.size / 2) {
                val at = i % (loop.size / 2) * 2
                if (i > 0) append(',')
                append('[').append(round(longitude(loop[at].toDouble()))).append(',').append(round(latitude(loop[at + 1].toDouble()))).append(']')
            }
            append(']')
        }
        val drawn = holes.map(::ring)
        val islets = islands.map(::ring)
        val world = (listOf("[[-180,-85],[180,-85],[180,85],[-180,85],[-180,-85]]") + drawn).joinToString(",", "[", "]")
        val cover = (listOf(world) + islets.map { "[$it]" }).joinToString(",", "[", "]")
        return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"que":"niebla"},"geometry":{"type":"MultiPolygon","coordinates":$cover}},""" +
            """{"type":"Feature","properties":{"que":"borde"},"geometry":{"type":"MultiLineString","coordinates":${(drawn + islets).joinToString(",", "[", "]")}}}]}"""
    }

    private fun round(degrees: Double) = Math.round(degrees * 1e6) / 1e6

    // --- Guardado ---

    /** Por fila, dónde empieza cada tramo de secciones seguidas y cuántas son. */
    fun toJson(): JSONObject = JSONObject().also { o ->
        open.groupBy(::row).forEach { (row, keys) ->
            val spans = JSONArray()
            var from = 0
            var count = 0
            for (q in keys.map(::column).sorted()) {
                if (count > 0 && q == from + count) count++ else {
                    if (count > 0) spans.put(from).put(count)
                    from = q
                    count = 1
                }
            }
            o.put("$row", spans.put(from).put(count))
        }
    }

    companion object {
        /** El lado de una sección, medido en el ecuador: cerca de Buenos Aires son unos 300 metros, y 510 de ancho. */
        private const val SIDE = 360.0
        private const val WORLD = 40_075_016.7
        /** Media sección de ancho, en lados. */
        private val HALF = sqrt(3.0) / 2
        const val COLUMNS = 64_272
        const val ROWS = 74_213
        private val CORNER_X = intArrayOf(0, 1, 1, 0, -1, -1)
        private val CORNER_Y = intArrayOf(-2, -1, 1, 2, 1, -1)
        /** La vecina del otro lado de cada borde. En las de arriba y abajo la columna depende de si la fila está corrida. */
        private val NEXT_Q = intArrayOf(0, 1, 0, -1, -1, -1)
        private val NEXT_R = intArrayOf(-1, 0, 1, 1, 0, -1)

        // Un solo número por sección o por esquina; el corrimiento evita los negativos del borde del mundo.
        private fun key(q: Int, r: Int) = (q + 10) * 1_000_000L + (r + 10)
        private fun column(key: Long) = (key / 1_000_000).toInt() - 10
        private fun row(key: Long) = (key % 1_000_000).toInt() - 10

        // El mapa se mide en medias secciones de ancho (x) y medios lados de alto (y): ahí los centros y las esquinas son números enteros.
        fun longitudeUnits(lon: Double) = (lon + 180) / 360 * WORLD / (SIDE * HALF)
        fun latitudeUnits(lat: Double) = (1 - asinh(tan(Math.toRadians(lat.coerceIn(-85.0, 85.0)))) / PI) / 2 * WORLD / (SIDE / 2)
        fun longitude(x: Double) = x * SIDE * HALF / WORLD * 360 - 180
        fun latitude(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - y * SIDE / WORLD))))

        private fun at(lat: Double, lon: Double): Long {
            val x = longitudeUnits(lon)
            val y = latitudeUnits(lat)
            // La más cercana entre las de las dos filas que la rodean.
            var best = 0L
            var near = Double.MAX_VALUE
            for (r in floor(y / 3).toInt()..floor(y / 3).toInt() + 1) {
                val q = Math.round((x - (r and 1)) / 2).toInt().coerceIn(0, COLUMNS)
                val dx = (2 * q + (r and 1) - x) * HALF
                val dy = (3 * r - y) / 2
                if (dx * dx + dy * dy < near) { near = dx * dx + dy * dy; best = key(q, r) }
            }
            return best
        }

        /** Las secciones con el centro dentro de un rectángulo. */
        inline fun inside(left: Double, top: Double, right: Double, bottom: Double, each: (Int, Int) -> Unit) {
            for (r in ceil(top / 3).toInt().coerceAtLeast(0)..floor(bottom / 3).toInt().coerceAtMost(ROWS)) {
                val odd = r and 1
                for (q in ceil((left - odd) / 2).toInt().coerceAtLeast(0)..floor((right - odd) / 2).toInt().coerceAtMost(COLUMNS)) each(q, r)
            }
        }

        /** El doble de la superficie, con signo. Una sección son 12. */
        fun area(loop: IntArray): Long {
            var sum = 0L
            val count = loop.size / 2
            for (i in 0 until count) {
                val n = (i + 1) % count
                sum += (loop[i * 2] - loop[0]).toLong() * (loop[n * 2 + 1] - loop[1]) - (loop[n * 2] - loop[0]).toLong() * (loop[i * 2 + 1] - loop[1])
            }
            return sum
        }

        @Throws(JSONException::class, IllegalArgumentException::class)
        fun fromJson(o: JSONObject) = FogSections().apply {
            for (name in o.keys()) {
                val row = name.toInt()
                val spans = o.getJSONArray(name)
                require(row in 0..ROWS && spans.length() % 2 == 0)
                for (i in 0 until spans.length() step 2) {
                    val from = spans.getInt(i)
                    val count = spans.getInt(i + 1)
                    require(from >= 0 && count in 1..COLUMNS && from + count <= COLUMNS + 1)
                    for (q in from until from + count) open += key(q, row)
                }
            }
        }

        /**
         * La 0.28 guardaba cuadritos de unos 30 metros (los del zoom 20), en bloques de 64 x 16. Cada sección pisada o pintada queda
         * entera; las que apenas se rozaron, no.
         */
        @Throws(JSONException::class, IllegalArgumentException::class)
        fun fromCells(o: JSONObject) = FogSections().apply {
            val span = (1 shl 20).toDouble()
            val counts = HashMap<Long, Int>()
            for (name in o.keys()) {
                val (x, y) = name.split('_').map { it.toInt() }
                val bytes = java.nio.ByteBuffer.wrap(Base64.getDecoder().decode(o.getString(name)))
                require(bytes.remaining() == 128)
                for (line in 0 until 16) {
                    val bits = bytes.long
                    if (bits == 0L) continue
                    val lat = Math.toDegrees(atan(sinh(PI * (1 - 2 * (y * 16 + line + 0.5) / span))))
                    for (i in 0 until 64) if (bits ushr i and 1L == 1L) counts.merge(at(lat, (x * 64 + i + 0.5) / span * 360 - 180), 1, Int::plus)
                }
            }
            for ((key, count) in counts) if (count >= 12) open += key
        }
    }
}

/** Qué se ganó al destapar: para avisar en el momento. */
class Find(val respect: Int, val text: String)

/** Niebla de guerra: el mapa arranca tapado y se destapa de a secciones, al pisarlas. Lo destapado queda solo en el teléfono. */
object Fog {
    private const val SOURCE = "niebla"
    private const val LAYER = "niebla"
    /** El barrio y la zona: a cuántos metros de Casa llegan. */
    const val NEAR = 1_000.0
    const val FAR = 3_000.0
    /** Más rápido que esto (unos 25 km/h) no es andar a pie ni en bici: no destapa, ni tampoco el minuto que sigue, por los semáforos. */
    private const val FAST = 7f
    private const val FAST_WAIT = 60_000L
    private const val MAX_ERROR = 60f
    private const val OLD = 120_000L
    /** Entre dos ubicaciones cercanas se supone que se fue caminando derecho. */
    private const val BRIDGE_METERS = 350f
    private const val BRIDGE_MS = 600_000L

    private var grid: FogSections? = null
    private var day = LocalDate.MIN
    private var today = 0
    /** Lo que se conocía del barrio la última vez que se marcó a mano: las marcas hasta ahí no pagan. */
    private var given = 0f
    private var last: Location? = null
    private var fastAt = -FAST_WAIT
    private var drawn: Pair<Int, String>? = null
    /** Cambia cada vez que se destapa algo. */
    @Volatile var turn = 0
        private set

    private fun file(context: Context) = AtomicFile(File(context.applicationContext.filesDir, "niebla.json"))

    @Synchronized private fun grid(context: Context): FogSections = grid ?: run {
        val saved = try { JSONObject(String(file(context).readFully())) } catch (_: IOException) { null } catch (_: JSONException) { null }
        take(saved).also {
            grid = it
            // Al pasar los cuadritos a secciones enteras se conoce más barrio de golpe: eso no paga.
            if (saved?.has("visto") == true) given = maxOf(given, near(context) ?: 0f)
        }
    }

    /** Al prenderla, se destapa por donde ya se salió con Entrenar. No paga: eso ya se cobró. */
    fun catchUp(context: Context) = edit(context) { grid ->
        val workouts = Workouts(context)
        for (run in workouts.runs()) for (part in Track.decode(workouts.track(run.id))) part.zipWithNext { (lat, lon), (toLat, toLon) ->
            val steps = ceil(Math.hypot(toLat - lat, (toLon - lon) * cos(Math.toRadians(lat))) * 111_320 / 20).toInt().coerceIn(1, 50)
            for (i in 0..steps) grid.reveal(lat + (toLat - lat) * i / steps, lon + (toLon - lon) * i / steps)
        }
    }

    private fun take(saved: JSONObject?): FogSections {
        day = try { LocalDate.parse(saved?.optString("dia").orEmpty()) } catch (_: java.time.DateTimeException) { LocalDate.MIN }
        // Hasta la 0.28 se contaban cuadritos: cada cien pagaban lo que ahora paga una sección.
        val old = saved?.optJSONObject("visto")
        today = (saved?.optInt("hoy") ?: 0).let { if (old == null) it else it / 100 }
        given = saved?.optDouble("pintado", 0.0)?.toFloat() ?: 0f
        return try { read(saved ?: JSONObject()) } catch (_: JSONException) { FogSections() } catch (_: RuntimeException) { FogSections() }
    }

    private fun read(saved: JSONObject) = saved.optJSONObject("visto")?.let(FogSections::fromCells) ?: FogSections.fromJson(saved.optJSONObject("secciones") ?: JSONObject())

    private fun save(context: Context) {
        val file = file(context)
        val out = try { file.startWrite() } catch (_: IOException) { return }
        try { out.write(export(context).toString().toByteArray()); file.finishWrite(out) } catch (_: IOException) { file.failWrite(out) }
    }

    @Synchronized fun export(context: Context): JSONObject = grid(context).let { JSONObject().put("dia", day.toString()).put("hoy", today).put("pintado", given.toDouble()).put("secciones", it.toJson()) }

    /** Revisa lo que trae una copia; si está dañado, falla. */
    fun check(saved: JSONObject) { read(saved) }

    @Synchronized fun restore(context: Context, saved: JSONObject) { grid = take(saved); last = null; changed(context) }

    /** Tapa todo de nuevo. El respeto ya ganado queda. */
    fun clear(context: Context) = swap(context, FogSections())

    /** Cambia a mano lo que ya se conoce. Devuelve cómo estaba antes, para deshacer. */
    @Synchronized fun edit(context: Context, change: (FogSections) -> Unit): FogSections {
        val grid = grid(context)
        val before = grid.copy()
        change(grid)
        swap(context, grid)
        return before
    }

    @Synchronized fun swap(context: Context, new: FogSections) {
        grid = new
        last = null
        given = near(context) ?: 0f
        changed(context)
    }

    private fun changed(context: Context) { turn++; save(context) }

    // --- Caminar ---

    /** Llegó una ubicación. Devuelve qué se ganó, o null si nada. */
    @Synchronized fun visit(context: Context, here: Location, fast: Float = FAST): Find? {
        if (!Prefs(context).fog) return null
        val now = here.elapsedRealtimeNanos / 1_000_000
        if (!here.hasAccuracy() || here.accuracy > MAX_ERROR || SystemClock.elapsedRealtime() - now > OLD) return null
        val before = last
        val meters = before?.distanceTo(here) ?: 0f
        val passed = before?.let { now - it.elapsedRealtimeNanos / 1_000_000 } ?: 0
        if (before != null && passed <= 0) return null
        last = here
        val pace = if (passed > 0) meters * 1000f / passed else 0f
        // Un salto corto puede ser el error del GPS; uno largo y rápido es un vehículo.
        if ((here.hasSpeed() && here.speed > fast) || (pace > fast && meters > MAX_ERROR)) { fastAt = now; return null }
        if (now - fastAt < FAST_WAIT) return null
        val grid = grid(context)
        var fresh = if (grid.reveal(here.latitude, here.longitude)) 1 else 0
        if (before != null && meters > 20 && meters < BRIDGE_METERS && passed < BRIDGE_MS && before.elapsedRealtimeNanos / 1_000_000 - fastAt >= FAST_WAIT) {
            val steps = (meters / 20).toInt()
            for (i in 1 until steps) {
                val t = i / steps.toDouble()
                if (grid.reveal(before.latitude + (here.latitude - before.latitude) * t, before.longitude + (here.longitude - before.longitude) * t)) fresh++
            }
        }
        if (fresh == 0) return null
        val date = LocalDate.now()
        if (date != day) { day = date; today = 0 }
        val paid = Pay.explore(today)
        today += fresh
        changed(context)
        return pay(context, date, paid)
    }

    /** Un pago por día, que crece con lo destapado, y uno por cada marca del barrio. */
    private fun pay(context: Context, date: LocalDate, paid: Int): Find? {
        val player = Player(context)
        val now = System.currentTimeMillis()
        val earned = Pay.explore(today)
        if (earned > paid) player.replace(Gain("z$date", now, "Zonas nuevas", earned, Stat.CALLE))
        val share = near(context)
        val known = if (share == null) emptySet() else player.gains().mapTo(HashSet()) { it.id }
        val marks = Pay.MARKS.filter { (percent, _) -> share != null && share * 100 >= percent && given * 100 < percent && "zb$percent" !in known }
        player.add(marks.map { (percent, respect) -> Gain("zb$percent", now, "$percent % del barrio", respect, Stat.CALLE) })
        val total = earned - paid + marks.sumOf { it.second }
        if (total <= 0) return null
        return Find(total, marks.lastOrNull()?.let { "Conocés el ${it.first} % del barrio" } ?: "Sección nueva")
    }

    private fun home(context: Context) = PlaceStore.all(context).firstOrNull { it.kind == PlaceKind.CASA }

    /** Cuánto se conoce alrededor de Casa; null si no está anotada. */
    @Synchronized fun near(context: Context, meters: Double = NEAR): Float? = home(context)?.let { grid(context).share(it.lat, it.lon, meters) }

    @Synchronized fun area(context: Context): Double = grid(context).area()

    /** Con un decimal mientras es poco: al principio, cada cuadra cuenta. */
    fun percent(share: Float): String = (share * 100).let { if (it < 10) "%.1f".format(java.util.Locale.forLanguageTag("es-AR"), it) else "${it.toInt()}" } + " %"

    // --- Mapa ---

    /** Lo primero que se pide después de un cambio tarda unos milisegundos. */
    @Synchronized fun data(context: Context): String {
        drawn?.let { (at, data) -> if (at == turn) return data }
        val grid = grid(context)
        return grid.geoJson().also { drawn = turn to it }
    }

    /** Agrega la fuente con una marca en lugar de los datos: [fill] los pone después, sin tener que leerlos como JSON. */
    fun source(sources: JSONObject) { sources.put(SOURCE, JSONObject().put("type", "geojson").put("data", MARK)) }
    fun fill(context: Context, style: String) = style.replace("\"$MARK\"", data(context))
    private const val MARK = "@niebla@"

    /** Color casi negro de la paleta, y el borde con el color principal. */
    fun layers(look: Look, density: Float): List<JSONObject> {
        val colors = Skin.of(look)
        val cover = if (Color.luminance(look.color(Tint.GROUND)) < 0.06f) Skin.mix(colors.base, Color.BLACK, 0.55f) else colors.base
        return listOf(
            JSONObject("""{"id":"$LAYER","type":"fill","source":"$SOURCE","filter":["==",["get","que"],"niebla"],
                "paint":{"fill-color":"${Look.css(cover)}","fill-opacity":$density,"fill-antialias":false}}"""),
            JSONObject("""{"id":"niebla-halo","type":"line","source":"$SOURCE","filter":["==",["get","que"],"borde"],"layout":{"line-join":"round"},
                "paint":{"line-color":"${Look.css(colors.accent)}","line-opacity":0.35,"line-blur":["interpolate",["linear"],["zoom"],12,2,17,10],"line-width":["interpolate",["linear"],["zoom"],12,3,17,14]}}"""),
            JSONObject("""{"id":"niebla-borde","type":"line","source":"$SOURCE","filter":["==",["get","que"],"borde"],"layout":{"line-join":"round"},
                "paint":{"line-color":"${Look.css(colors.accent)}","line-opacity":0.8,"line-width":["interpolate",["linear"],["zoom"],12,0.6,17,1.8]}}"""),
        )
    }

    /** Cambia lo tapado que se ve, sin volver a cargar el mapa. */
    fun update(style: org.maplibre.android.maps.Style, data: String) {
        if (style.isFullyLoaded) style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>(SOURCE)?.setGeoJson(data)
    }

    fun thin(style: org.maplibre.android.maps.Style?, density: Float) {
        if (style?.isFullyLoaded == true) style.getLayer(LAYER)?.setProperties(org.maplibre.android.style.layers.PropertyFactory.fillOpacity(density))
    }
}
