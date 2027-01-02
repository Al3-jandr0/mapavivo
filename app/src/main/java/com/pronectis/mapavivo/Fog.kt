package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Color
import android.location.Location
import android.os.SystemClock
import android.util.AtomicFile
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
import kotlin.math.tan

/**
 * Lo que ya se destapó, en cuadritos de unos 30 metros (los del mapa en el zoom 20). Van juntos de a 32 x 32, un bit cada uno:
 * toda una ciudad caminada entra en pocos KB.
 */
class FogGrid {
    private val blocks = HashMap<Long, LongArray>()
    var size = 0
        private set

    fun has(x: Int, y: Int): Boolean = blocks[key(x, y)]?.let { it[slot(x, y)] ushr (x and 63) and 1L == 1L } ?: false

    private fun key(x: Int, y: Int) = (x shr 6).toLong() shl 32 or (y shr 4).toLong()
    private fun slot(x: Int, y: Int) = y and 15

    private fun open(x: Int, y: Int): Boolean {
        val block = blocks.getOrPut(key(x, y)) { LongArray(16) }
        val bit = 1L shl (x and 63)
        if (block[slot(x, y)] and bit != 0L) return false
        block[slot(x, y)] = block[slot(x, y)] or bit
        size++
        return true
    }

    /** Recorre los cuadritos cuyo centro queda a menos de [meters]. */
    private inline fun around(lat: Double, lon: Double, meters: Double, each: (Int, Int) -> Unit) {
        val x = column(lon)
        val y = line(lat)
        val reach = meters / side(lat)
        for (row in floor(y - reach).toInt()..ceil(y + reach).toInt()) for (col in floor(x - reach).toInt()..ceil(x + reach).toInt()) {
            val dx = col + 0.5 - x
            val dy = row + 0.5 - y
            if (dx * dx + dy * dy <= reach * reach && row in 0 until SPAN && col in 0 until SPAN) each(col, row)
        }
    }

    /** Destapa alrededor de un punto. Devuelve cuántos cuadritos eran nuevos. */
    fun reveal(lat: Double, lon: Double, meters: Double = REACH): Int {
        var fresh = 0
        around(lat, lon, meters) { x, y -> if (open(x, y)) fresh++ }
        return fresh
    }

    /** Vuelve a tapar alrededor de un punto. */
    fun cover(lat: Double, lon: Double, meters: Double) = around(lat, lon, meters) { x, y ->
        val block = blocks[key(x, y)]
        val bit = 1L shl (x and 63)
        if (block != null && block[slot(x, y)] and bit != 0L) { block[slot(x, y)] = block[slot(x, y)] and bit.inv(); size-- }
    }

    fun copy() = FogGrid().also { new -> blocks.forEach { (key, block) -> new.blocks[key] = block.copyOf() }; new.size = size }

    /** Qué parte está destapada a [meters] a la redonda, de 0 a 1. */
    fun share(lat: Double, lon: Double, meters: Double): Float {
        var all = 0
        var open = 0
        around(lat, lon, meters) { x, y -> all++; if (has(x, y)) open++ }
        return if (all == 0) 0f else open / all.toFloat()
    }

    /** Superficie destapada, en km². */
    fun area(): Double = blocks.entries.sumOf { (key, block) ->
        val side = side(latitude(((key and 0xFFFFFFFFL) * 16 + 8).toDouble()))
        block.sumOf { it.countOneBits() } * side * side / 1e6
    }

    // --- Dibujo ---

    /** El contorno de lo destapado, en octavos de cuadrito y ya redondeado. Lo que va en el sentido del reloj es un hueco en la niebla; al revés, una isla tapada. */
    fun loops(): List<IntArray> {
        // Cada borde se guarda por donde empieza, con lo destapado a la derecha. En una esquina que tocan dos cuadritos empiezan dos.
        val edges = HashMap<Long, Int>()
        fun edge(x: Int, y: Int, way: Int) { val at = spot(x, y); edges[at] = (edges[at] ?: 0) or (1 shl way) }
        for ((key, block) in blocks) for (row in 0 until 16) {
            val bits = block[row]
            if (bits == 0L) continue
            val y = ((key and 0xFFFFFFFFL) * 16 + row).toInt()
            for (i in 0 until 64) {
                if (bits ushr i and 1L == 0L) continue
                val x = ((key ushr 32) * 64 + i).toInt()
                if (!has(x, y - 1)) edge(x, y, EAST)
                if (!has(x + 1, y)) edge(x + 1, y, SOUTH)
                if (!has(x, y + 1)) edge(x + 1, y + 1, WEST)
                if (!has(x - 1, y)) edge(x, y + 1, NORTH)
            }
        }
        val loops = mutableListOf<IntArray>()
        while (edges.isNotEmpty()) {
            val start = edges.keys.first()
            var x = (start ushr 32).toInt()
            var y = start.toInt()
            var way = Integer.numberOfTrailingZeros(edges.getValue(start))
            val middles = ArrayList<Int>()
            while (true) {
                val at = spot(x, y)
                val left = edges[at] ?: break
                // Donde se cruzan dos, doblar a la derecha sigue el mismo cuadrito.
                if (middles.isNotEmpty()) way = (1 downTo -1).map { (way + it) and 3 }.first { left shr it and 1 == 1 }
                val rest = left and (1 shl way).inv()
                if (rest == 0) edges.remove(at) else edges[at] = rest
                middles += x * 8 + DX[way] * 4
                middles += y * 8 + DY[way] * 4
                x += DX[way]
                y += DY[way]
                if (spot(x, y) == start && (edges[start] ?: 0) shr ((way + 1) and 3) and 1 == 0) break
            }
            loops += smooth(middles)
        }
        return loops
    }

    private fun spot(x: Int, y: Int) = x.toLong() shl 32 or y.toLong()

    /** Corta cada esquina y saca los puntos que quedan en línea recta. */
    private fun smooth(middles: List<Int>): IntArray {
        val count = middles.size / 2
        val cut = IntArray(count * 4)
        for (i in 0 until count) {
            val next = (i + 1) % count
            for (axis in 0..1) {
                val a = middles[i * 2 + axis]
                val b = middles[next * 2 + axis]
                cut[i * 4 + axis] = (3 * a + b) / 4
                cut[i * 4 + 2 + axis] = (a + 3 * b) / 4
            }
        }
        val total = cut.size / 2
        val out = ArrayList<Int>()
        for (i in 0 until total) {
            val p = (i + total - 1) % total
            val n = (i + 1) % total
            val turn = (cut[i * 2] - cut[p * 2]).toLong() * (cut[n * 2 + 1] - cut[i * 2 + 1]) - (cut[i * 2 + 1] - cut[p * 2 + 1]).toLong() * (cut[n * 2] - cut[i * 2])
            if (turn != 0L) { out += cut[i * 2]; out += cut[i * 2 + 1] }
        }
        return out.toIntArray()
    }

    /** El mundo tapado menos lo destapado, y el borde aparte. */
    fun geoJson(): String {
        val loops = loops()
        val (holes, islands) = loops.partition { area(it) > 0 }
        fun ring(loop: IntArray) = buildString(loop.size * 11) {
            append('[')
            for (i in 0..loop.size / 2) {
                val at = i % (loop.size / 2) * 2
                if (i > 0) append(',')
                append('[').append(round(longitude(loop[at] / 8.0))).append(',').append(round(latitude(loop[at + 1] / 8.0))).append(']')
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

    fun toJson(): JSONObject = JSONObject().also { o -> blocks.forEach { (key, block) ->
        val bytes = java.nio.ByteBuffer.allocate(128).apply { block.forEach(::putLong) }.array()
        o.put("${key ushr 32}_${key and 0xFFFFFFFFL}", Base64.getEncoder().withoutPadding().encodeToString(bytes))
    } }

    companion object {
        /** Cuánto se ve alrededor de uno, en metros: alcanza para destapar las dos veredas y el frente de la manzana. */
        const val REACH = 60.0
        private const val SPAN = 1 shl 20
        private const val EAST = 0
        private const val SOUTH = 1
        private const val WEST = 2
        private const val NORTH = 3
        private val DX = intArrayOf(1, 0, -1, 0)
        private val DY = intArrayOf(0, 1, 0, -1)

        fun column(lon: Double) = (lon + 180) / 360 * SPAN
        fun line(lat: Double) = (1 - asinh(tan(Math.toRadians(lat))) / PI) / 2 * SPAN
        fun longitude(x: Double) = x / SPAN * 360 - 180
        fun latitude(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y / SPAN))))
        /** Lo que mide un cuadrito de lado, en metros. */
        fun side(lat: Double) = 40_075_016.7 / SPAN * cos(Math.toRadians(lat))

        /** El doble de la superficie, con signo. */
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
        fun fromJson(o: JSONObject) = FogGrid().apply {
            for (name in o.keys()) {
                val (x, y) = name.split('_').map { it.toLong() }
                require(x in 0 until SPAN / 64 && y in 0 until SPAN / 16)
                val bytes = java.nio.ByteBuffer.wrap(Base64.getDecoder().decode(o.getString(name)))
                require(bytes.remaining() == 128)
                val block = LongArray(16) { bytes.long }
                blocks[x shl 32 or y] = block
                size += block.sumOf { it.countOneBits() }
            }
        }
    }
}

/** Qué se ganó al destapar: para avisar en el momento. */
class Find(val respect: Int, val text: String)

/** Niebla de guerra: el mapa arranca tapado y se destapa por donde se camina. Lo destapado queda solo en el teléfono. */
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

    private var grid: FogGrid? = null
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

    @Synchronized private fun grid(context: Context): FogGrid = grid ?: run {
        val saved = try { JSONObject(String(file(context).readFully())) } catch (_: IOException) { null } catch (_: JSONException) { null }
        take(saved).also {
            grid = it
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

    private fun take(saved: JSONObject?): FogGrid {
        day = try { LocalDate.parse(saved?.optString("dia").orEmpty()) } catch (_: java.time.DateTimeException) { LocalDate.MIN }
        today = saved?.optInt("hoy") ?: 0
        given = saved?.optDouble("pintado", 0.0)?.toFloat() ?: 0f
        return try { FogGrid.fromJson(saved?.optJSONObject("visto") ?: JSONObject()) } catch (_: JSONException) { FogGrid() } catch (_: RuntimeException) { FogGrid() }
    }

    private fun save(context: Context) {
        val file = file(context)
        val out = try { file.startWrite() } catch (_: IOException) { return }
        try { out.write(export(context).toString().toByteArray()); file.finishWrite(out) } catch (_: IOException) { file.failWrite(out) }
    }

    @Synchronized fun export(context: Context): JSONObject = grid(context).let { JSONObject().put("dia", day.toString()).put("hoy", today).put("pintado", given.toDouble()).put("visto", it.toJson()) }

    /** Revisa lo que trae una copia; si está dañado, falla. */
    fun check(saved: JSONObject) { FogGrid.fromJson(saved.getJSONObject("visto")) }

    @Synchronized fun restore(context: Context, saved: JSONObject) { grid = take(saved); last = null; changed(context) }

    /** Tapa todo de nuevo. El respeto ya ganado queda. */
    fun clear(context: Context) = swap(context, FogGrid())

    /** Cambia a mano lo que ya se conoce. Devuelve cómo estaba antes, para deshacer. */
    @Synchronized fun edit(context: Context, change: (FogGrid) -> Unit): FogGrid {
        val grid = grid(context)
        val before = grid.copy()
        change(grid)
        swap(context, grid)
        return before
    }

    @Synchronized fun swap(context: Context, new: FogGrid) {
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
        var fresh = grid.reveal(here.latitude, here.longitude)
        if (before != null && meters > 20 && meters < BRIDGE_METERS && passed < BRIDGE_MS && before.elapsedRealtimeNanos / 1_000_000 - fastAt >= FAST_WAIT) {
            val steps = (meters / 20).toInt()
            for (i in 1 until steps) {
                val t = i / steps.toDouble()
                fresh += grid.reveal(before.latitude + (here.latitude - before.latitude) * t, before.longitude + (here.longitude - before.longitude) * t)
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
        return Find(total, marks.lastOrNull()?.let { "Conocés el ${it.first} % del barrio" } ?: "Zona nueva")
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
