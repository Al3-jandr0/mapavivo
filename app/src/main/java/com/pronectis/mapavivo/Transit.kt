package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.lang.ref.SoftReference
import java.text.Normalizer
import java.util.zip.GZIPInputStream
import kotlin.math.cos
import kotlin.math.hypot

/** Recorridos de colectivos. Vienen con la app, así que andan sin internet; los arma tools/transporte.py, que explica el formato. */
class BusNet private constructor(private val stops: IntArray, val lines: List<Line>) {
    /** Un sentido de un ramal. [spots] alterna latitud y longitud en cienmilésimos de grado; [stops] son posiciones en la lista de paradas. */
    class Way(val head: String, val spots: IntArray, val stops: IntArray)

    class Branch(val name: String, val ways: List<Way>)

    class Line(val number: String, val zone: String, val branches: List<Branch>) {
        val id get() = "$number|$zone"
        /** Las municipales repiten número en distintos partidos: ahí el partido es lo que las distingue. */
        val title get() = when {
            zone.isNotEmpty() -> "Línea $number · $zone"
            number[0].isDigit() -> "Línea $number"
            else -> number
        }
        /** Lo que entra en el cartelito: "60", "Este", "T1" de "Trambus T1". */
        val badge get() = number.substringAfterLast(' ').let { if (it.length > 5) it.take(3) + "." else it }
        /** Todos los ramales, o el que está en esa posición. */
        fun pick(branch: Int) = branches.getOrNull(branch)?.let { listOf(it) } ?: branches

        /** Sur, oeste, norte y este de lo que recorre. */
        fun bounds(branch: Int): DoubleArray? {
            val all = pick(branch).flatMap { it.ways }.filter { it.spots.isNotEmpty() }
            if (all.isEmpty()) return null
            fun edge(first: Int, max: Boolean) = all.map { way -> (first until way.spots.size step 2).map { way.spots[it] }.let { if (max) it.max() else it.min() } }.let { if (max) it.max() else it.min() } / E5
            return doubleArrayOf(edge(0, false), edge(1, false), edge(0, true), edge(1, true))
        }

        val detail get() = branches.firstOrNull()?.name.orEmpty().substringAfter(" · ")
    }

    /** La línea, la parada más cercana y a cuántos metros queda. */
    class Found(val line: Line, val meters: Float, val lat: Double, val lon: Double)

    fun line(id: String) = lines.firstOrNull { it.id == id }

    /** Líneas que paran a menos de [meters], de la más cercana a la más lejana. */
    fun near(lat: Double, lon: Double, meters: Float): List<Found> {
        val close = HashMap<Int, Float>()
        for (i in 0 until stops.size / 2) distance(i, lat, lon).let { if (it <= meters) close[i] = it }
        if (close.isEmpty()) return emptyList()
        return lines.mapNotNull { line -> nearest(line.branches) { close[it] }?.let { found(line, it) } }.sortedBy { it.meters }
    }

    /** La parada de la línea más cercana a ese punto, en todos sus ramales o en uno. */
    fun stopOf(line: Line, branch: Int, lat: Double, lon: Double): Found? =
        nearest(line.pick(branch)) { distance(it, lat, lon) }?.let { found(line, it) }

    private fun found(line: Line, stop: Pair<Int, Float>) = Found(line, stop.second, stops[stop.first * 2] / E5, stops[stop.first * 2 + 1] / E5)

    /**
     * Lo que se escribe en el buscador: un número ("60", "línea 60", "60 J") o un lugar que figure en el nombre de un ramal.
     * Primero va el número exacto y después los que empiezan igual.
     */
    fun find(text: String): List<Line> {
        val query = plain(text).replace(NOISE, " ").trim()
        if (query.isEmpty()) return emptyList()
        val number = NUMBER.find(query)?.value
        if (number != null) {
            val exact = lines.filter { it.number.takeWhile(Char::isDigit) == number }
            val found = exact + lines.filter { it !in exact && it.number.startsWith(number) }
            // Varias líneas quedaron adentro de otra, que las nombra: "Cartel rojo ex 99".
            if (exact.isEmpty()) Regex("\\b(ex|x) ?$number\\b").let { old -> return lines.filter { line -> line !in found && line.branches.any { old.containsMatchIn(plain(it.name.substringBefore(" · "))) } } + found }
            return found
        }
        if (query.length < 3) return emptyList()
        val words = query.split(' ').filter { it.isNotEmpty() }
        return lines.filter { line -> (listOf(line.title) + line.branches.map { it.name }).any { name -> plain(name).let { n -> words.all { it in n } } } }
    }

    /** El recorrido para dibujarlo en el mapa: ida, vuelta y paradas de todos los ramales o de uno. */
    fun draw(line: Line, branch: Int): String {
        val out = StringBuilder("""{"type":"FeatureCollection","features":[""")
        fun feature(kind: String, type: String, at: String) {
            if (out.last() != '[') out.append(',')
            out.append("""{"type":"Feature","properties":{"tipo":"$kind","linea":${JSONObject.quote(line.number)}},"geometry":{"type":"$type","coordinates":$at}}""")
        }
        fun spot(lat: Int, lon: Int) = "[${lon / E5},${lat / E5}]"
        val seen = HashSet<Int>()
        for (way in line.pick(branch).flatMap { it.ways }) {
            if (way.spots.size < 4) continue
            feature("via", "LineString", (0 until way.spots.size / 2).joinToString(",", "[", "]") { spot(way.spots[it * 2], way.spots[it * 2 + 1]) })
            seen += way.stops.asList()
        }
        seen.forEach { feature("parada", "Point", spot(stops[it * 2], stops[it * 2 + 1])) }
        return out.append("]}").toString()
    }

    private fun nearest(branches: List<Branch>, far: (Int) -> Float?): Pair<Int, Float>? {
        var best: Pair<Int, Float>? = null
        for (branch in branches) for (way in branch.ways) for (stop in way.stops) {
            val d = far(stop) ?: continue
            if (best == null || d < best!!.second) best = stop to d
        }
        return best
    }

    private fun distance(stop: Int, lat: Double, lon: Double): Float {
        val y = (stops[stop * 2] / E5 - lat) * 110_950
        val x = (stops[stop * 2 + 1] / E5 - lon) * 111_320 * cos(Math.toRadians(lat))
        return hypot(x, y).toFloat()
    }

    companion object {
        private const val E5 = 1e5
        private val NUMBER = Regex("[0-9]+")
        private val NOISE = Regex("\\b(la|el|linea|lineas|colectivo|colectivos|bondi|ramal)\\b")

        /** Sin mayúsculas ni tildes. */
        fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

        fun read(input: InputStream): BusNet {
            val data = GZIPInputStream(input).use { it.readBytes() }
            var at = 0
            fun num(): Int {
                var n = 0
                var shift = 0
                while (true) {
                    val b = data[at++].toInt()
                    n = n or ((b and 127) shl shift)
                    if (b >= 0) return n
                    shift += 7
                }
            }
            fun signed() = num().let { if (it and 1 == 0) it shr 1 else -(it + 1 shr 1) }
            fun text() = num().let { size -> String(data, at, size, Charsets.UTF_8).also { at += size } }
            fun spots(): IntArray {
                val out = IntArray(num() * 2)
                for (i in out.indices) out[i] = signed() + if (i > 1) out[i - 2] else 0
                return out
            }
            val stops = spots()
            return BusNet(stops, List(num()) {
                Line(text(), text(), List(num()) {
                    Branch(text(), List(num()) {
                        Way(text(), spots(), IntArray(num()).also { ids -> for (i in ids.indices) ids[i] = signed() + if (i > 0) ids[i - 1] else 0 })
                    })
                })
            })
        }
    }
}

/** Una línea de subte o el Premetro, con los colores de su señalización. */
class Subte(val id: String, val name: String, val color: Int, val ink: Int, val ways: List<List<Pair<Double, Double>>>, val stops: List<Stop>) {
    class Stop(val name: String, val lat: Double, val lon: Double)

    val title get() = if (id.length == 1) "Línea $id" else id
    val badge get() = if (id.length == 1) id else "P"
    val image get() = "subte-$badge"
}

/** Subtes y colectivos en el mapa: qué se eligió ver, los datos y las capas del estilo, que usan también el fondo de pantalla y las miniapps. */
object Transit {
    const val STATIONS = "subte-estaciones"
    private const val NAMES = "subte-nombres"
    private const val SUBTE = "subte"
    private const val BUS = "colectivo"
    private const val ARROW = "colectivo-flecha"
    private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""
    private const val INK = "#14151a"
    val stationLayers = arrayOf(STATIONS, NAMES)

    private var net = SoftReference<BusNet>(null)
    private var subte: List<Subte>? = null

    /** Tarda la primera vez: llamar fuera del hilo principal. */
    @Synchronized fun buses(context: Context): BusNet =
        net.get() ?: context.assets.open("transporte/colectivos.bin").use { BusNet.read(it) }.also { net = SoftReference(it) }

    fun subte(context: Context): List<Subte> = subte ?: JSONArray(context.assets.open("transporte/subte.json").bufferedReader().use { it.readText() }).let { all ->
        List(all.length()) { i ->
            val line = all.getJSONObject(i)
            val ways = line.getJSONArray("ways")
            val stops = line.getJSONArray("stops")
            Subte(line.getString("id"), line.getString("name"), Color.parseColor(line.getString("color")), Color.parseColor(line.getString("ink")),
                List(ways.length()) { w -> ways.getJSONArray(w).let { way -> List(way.length()) { way.getJSONArray(it).let { p -> p.getDouble(0) to p.getDouble(1) } } } },
                List(stops.length()) { stops.getJSONArray(it).let { s -> Subte.Stop(s.getString(0), s.getDouble(1), s.getDouble(2)) } })
        }
    }.also { subte = it }

    // --- Lo elegido ---

    private fun file(context: Context) = File(context.filesDir, "recorrido.json")

    /** Deja la línea puesta en el mapa; null la saca. El dibujo queda en un archivo para no leer toda la red cada vez que se arma el mapa. */
    fun show(context: Context, line: BusNet.Line?, branch: Int = ALL) {
        val prefs = Prefs(context)
        if (line == null) { file(context).delete(); prefs.bus = null } else {
            file(context).writeText(buses(context).draw(line, branch))
            prefs.bus = line.id to branch
        }
    }

    // --- Mapa ---

    fun subteData(context: Context): String {
        if (!Prefs(context).subte) return EMPTY
        val features = JSONArray()
        fun feature(line: Subte, name: String?, type: String, at: JSONArray) = features.put(JSONObject().put("type", "Feature")
            .put("properties", JSONObject().put("linea", line.id).put("color", css(line.color)).put("icono", line.image).put("nombre", name.orEmpty()))
            .put("geometry", JSONObject().put("type", type).put("coordinates", at)))
        fun spot(lat: Double, lon: Double) = JSONArray().put(lon).put(lat)
        subte(context).forEach { line ->
            line.ways.forEach { way -> feature(line, null, "LineString", JSONArray(way.map { spot(it.first, it.second) })) }
            line.stops.forEach { feature(line, it.name, "Point", spot(it.lat, it.lon)) }
        }
        return JSONObject().put("type", "FeatureCollection").put("features", features).toString()
    }

    fun busData(context: Context): String = if (Prefs(context).bus == null) EMPTY else
        try { file(context).readText() } catch (_: java.io.IOException) { EMPTY }

    /** Las fuentes van siempre, aunque estén vacías: así se prende o se cambia de línea sin volver a cargar el mapa. */
    fun sources(context: Context, sources: JSONObject) {
        fun source(data: String) = JSONObject().put("type", "geojson").put("data", JSONObject(data))
        sources.put(SUBTE, source(subteData(context))).put(BUS, source(busData(context)))
    }

    fun update(context: Context, style: org.maplibre.android.maps.Style) {
        fun put(id: String, data: String) = style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>(id)?.setGeoJson(data)
        put(SUBTE, subteData(context))
        put(BUS, busData(context))
    }

    /** Los trazados, por encima de calles y edificios y por debajo de los nombres. */
    fun lines(color: Int): List<JSONObject> {
        fun line(id: String, source: String, color: Any, width: String, opacity: Double = 1.0) = JSONObject(
            """{"id":"$id","type":"line","source":"$source","filter":["==",["geometry-type"],"LineString"],"layout":{"line-cap":"round","line-join":"round"},
                "paint":{"line-width":["interpolate",["linear"],["zoom"],$width],"line-opacity":$opacity}}""").apply { getJSONObject("paint").put("line-color", color) }
        val own = JSONArray().put("get").put("color")
        return listOf(
            line("subte-borde", SUBTE, INK, "10,3.5,13,6,16,10", 0.85),
            line("subte-linea", SUBTE, own, "10,2,13,4,16,7"),
            line("colectivo-borde", BUS, INK, "10,4,13,6.5,16,10.5", 0.85),
            line("colectivo-linea", BUS, css(color), "10,2.4,13,4.5,16,7.5"),
            JSONObject("""{"id":"colectivo-sentido","type":"symbol","source":"$BUS","minzoom":13,"filter":["==",["geometry-type"],"LineString"],
                "layout":{"symbol-placement":"line","symbol-spacing":70,"icon-image":"$ARROW","icon-size":["interpolate",["linear"],["zoom"],13,0.55,16,0.9],
                "icon-rotation-alignment":"map","icon-allow-overlap":true,"icon-ignore-placement":true}}"""),
            JSONObject("""{"id":"colectivo-paradas","type":"circle","source":"$BUS","minzoom":13.5,"filter":["==",["geometry-type"],"Point"],
                "paint":{"circle-radius":["interpolate",["linear"],["zoom"],13.5,2,16,4.5],"circle-color":"#ffffff","circle-stroke-color":"$INK","circle-stroke-width":1.5}}"""),
        )
    }

    /** Estaciones y número de la línea: van últimos para que ningún otro cartel les gane el lugar. */
    fun labels(font: Any, color: Int): List<JSONObject> = listOf(
        JSONObject("""{"id":"colectivo-numero","type":"symbol","source":"$BUS","minzoom":10.5,"filter":["==",["geometry-type"],"LineString"],
            "layout":{"symbol-placement":"line","symbol-spacing":260,"text-field":["get","linea"],"text-size":15,"text-rotation-alignment":"viewport","text-pitch-alignment":"viewport"},
            "paint":{"text-color":"${css(color)}","text-halo-color":"$INK","text-halo-width":2.2}}"""),
        JSONObject("""{"id":"subte-puntos","type":"circle","source":"$SUBTE","minzoom":11,"maxzoom":12.6,"filter":["==",["geometry-type"],"Point"],
            "paint":{"circle-radius":2.6,"circle-color":"#ffffff","circle-stroke-color":"$INK","circle-stroke-width":1.2}}"""),
        JSONObject("""{"id":"$NAMES","type":"symbol","source":"$SUBTE","minzoom":13.3,"filter":["==",["geometry-type"],"Point"],
            "layout":{"text-field":["get","nombre"],"text-size":12.5,"text-anchor":"top","text-offset":[0,1.05],"text-max-width":8,"text-padding":1},
            "paint":{"text-color":"#ffffff","text-halo-color":"$INK","text-halo-width":1.6}}"""),
        JSONObject("""{"id":"$STATIONS","type":"symbol","source":"$SUBTE","minzoom":12.6,"filter":["==",["geometry-type"],"Point"],
            "layout":{"icon-image":["get","icono"],"icon-size":["interpolate",["linear"],["zoom"],12.6,0.6,15,1],"icon-allow-overlap":true}}"""),
    ).onEach { layer -> layer.optJSONObject("layout")?.let { if (it.has("text-field")) it.put("text-font", font) } }

    fun images(context: Context): Map<String, Bitmap> = subte(context).associate { it.image to badge(context, it, 22f) } + (ARROW to arrow(context))

    fun image(context: Context, id: String): Bitmap? = if (id.startsWith("subte-") || id == ARROW) images(context)[id] else null

    /** La letra de la línea en su círculo de color. */
    fun badge(context: Context, line: Subte, sizeDp: Float): Bitmap = bitmap(context, sizeDp) { canvas, size ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawCircle(size / 2, size / 2, size / 2, paint.apply { color = Color.WHITE })
        canvas.drawCircle(size / 2, size / 2, size * 0.43f, paint.apply { color = line.color })
        paint.apply { color = line.ink; textSize = size * 0.66f; textAlign = Paint.Align.CENTER; typeface = MiniUi.face(context) }
        canvas.drawText(line.badge, size / 2, size / 2 - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun arrow(context: Context) = bitmap(context, 12f) { canvas, size ->
        canvas.drawPath(Path().apply { moveTo(size * .34f, size * .2f); lineTo(size * .7f, size * .5f); lineTo(size * .34f, size * .8f) },
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14151A.toInt(); style = Paint.Style.STROKE; strokeWidth = size * .17f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND })
    }

    private fun bitmap(context: Context, sizeDp: Float, draw: (Canvas, Float) -> Unit): Bitmap {
        val size = (sizeDp * context.resources.displayMetrics.density).toInt()
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            density = context.resources.displayMetrics.densityDpi
            draw(Canvas(this), size.toFloat())
        }
    }

    private fun css(color: Int) = "#%06x".format(color and 0xFFFFFF)

    /** Todos los ramales de la línea. */
    const val ALL = -1
}
