package com.pronectis.mapavivo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Colores que se pueden cambiar en un estilo. */
enum class Tint(val title: String, val original: (World) -> Int) {
    WATER("Agua", { it.water }),
    GROUND("Suelo", { it.ground }),
    PARK("Parques", { it.park }),
    BUILDING("Edificios", { it.building }),
    ROAD("Calles", { it.road }),
    AVENUE("Avenidas", { it.avenue }),
    MAJOR("Rutas y autopistas", { it.major }),
    TEXT("Textos", { it.text }),
    ME("Tu posición", { it.accent }),
}

/** Capas que se pueden mostrar u ocultar. [original] dice si el estilo las trae a la vista. */
enum class Part(val title: String, val original: (World) -> Boolean) {
    BUILDINGS("Edificios", { true }),
    BUILDINGS_3D("Edificios en 3D", { true }),
    ROADS("Calles", { true }),
    STREET_NAMES("Nombres de calles", { it != World.LEONIDA_MISIONES && it != World.LEONIDA_NOCHE }),
    ZONE_NAMES("Nombres de zonas y agua", { true }),
    SHOPS("Negocios y lugares públicos", { true }),
    PARKS("Parques", { true }),
}

/**
 * Cómo se ve un mundo: el estilo original más los retoques del usuario. Todos los estilos comparten
 * los nombres de capas de OpenMapTiles, así que los mismos retoques sirven para cualquiera.
 */
class Look private constructor(val world: World, private val tweaks: JSONObject) {

    fun color(tint: Tint): Int = if (tweaks.has(tint.name)) tweaks.getInt(tint.name) else tint.original(world)
    fun shows(part: Part): Boolean = tweaks.optBoolean(part.name, part.original(world))
    val roadWidth: Float get() = tweaks.optDouble(ROAD_WIDTH, 1.0).toFloat()
    val buildingHeight: Float get() = tweaks.optDouble(BUILDING_HEIGHT, DEFAULT_HEIGHT.toDouble()).toFloat()

    fun set(tint: Tint, color: Int) { tweaks.put(tint.name, color) }
    fun set(part: Part, visible: Boolean) { tweaks.put(part.name, visible) }
    fun setRoadWidth(value: Float) { tweaks.put(ROAD_WIDTH, value.toDouble()) }
    fun setBuildingHeight(value: Float) { tweaks.put(BUILDING_HEIGHT, value.toDouble()) }

    fun save(prefs: Prefs) = prefs.saveTweaks(world, tweaks.toString())

    /** Solo se tocan los colores que el usuario cambió: el resto queda exactamente como en el original. */
    private fun changed(tint: Tint): String? = if (tweaks.has(tint.name)) css(color(tint)) else null

    /** [hidden]: rubros que no van en este mapa. */
    fun styleJson(context: Context, hidden: Set<String> = emptySet(), near: Near? = null): String {
        val style = JSONObject(context.assets.open("styles/${world.file}.json").bufferedReader().use { it.readText() })
        val source = style.getJSONArray("layers")
        val layers = JSONArray()
        var extruded = false
        val route = Skin.now.button
        Transit.sources(context, style.getJSONObject("sources"))
        var font: JSONArray? = null
        val prefs = Prefs(context)
        val fog = prefs.fog
        if (fog) Fog.source(style.getJSONObject("sources"))
        for (i in 0 until source.length()) {
            val layer = source.getJSONObject(i)
            // Los edificios en 3D van debajo de los textos para no taparlos.
            if (!extruded && layer.getString("type") == "symbol" && !layer.getString("id").startsWith("road_")) {
                extruded = true
                if (shows(Part.BUILDINGS) && shows(Part.BUILDINGS_3D)) layers.put(extrusion())
                if (!fog) Transit.lines(route).forEach(layers::put)
            }
            if (layer.getString("type") == "fill-extrusion") continue
            restyle(layer)
            if (layer.getString("id") == "label_town") font = layer.optJSONObject("layout")?.optJSONArray("text-font")
            layers.put(layer)
        }
        val groups = Prefs(context).shopGroups()
        if (shows(Part.SHOPS) && groups.isNotEmpty()) {
            val halo = if (android.graphics.Color.luminance(color(Tint.TEXT)) > 0.4f) "#14151a" else "#ffffff"
            layers.put(ShopGroup.layer(groups, font ?: JSONArray().put("Noto Sans Regular"), css(color(Tint.TEXT)), halo, Prefs(context).shopNames, hidden, near))
        }
        // Tapa también negocios y nombres. Las líneas que se pidió ver quedan por encima.
        if (fog) { Fog.layers(this, prefs.fogDensity).forEach(layers::put); Transit.lines(route).forEach(layers::put) }
        Transit.labels(font ?: JSONArray().put("Noto Sans Regular"), route).forEach(layers::put)
        return style.put("layers", layers).toString().let { if (fog) Fog.fill(context, it) else it }
    }

    private fun restyle(layer: JSONObject) {
        val id = layer.getString("id")
        val type = layer.getString("type")
        val paint = layer.optJSONObject("paint") ?: JSONObject().also { layer.put("paint", it) }
        when {
            type == "background" -> changed(Tint.GROUND)?.let { paint.put("background-color", it) }
            type == "symbol" -> {
                changed(Tint.TEXT)?.let {
                    paint.put("text-color", it)
                    paint.put("text-halo-color", if (android.graphics.Color.luminance(color(Tint.TEXT)) > 0.4f) "#14151a" else "#ffffff")
                }
                when {
                    id.startsWith("highway-") || id.startsWith("road_") -> show(layer, shows(Part.STREET_NAMES))
                    // Los reemplazan los íconos de [ShopGroup].
                    id.startsWith("poi_") -> show(layer, false)
                    else -> show(layer, shows(Part.ZONE_NAMES))
                }
            }
            // El dibujo de tinta de las plantas ensucia los volúmenes.
            id == "atlas-building-ink" && shows(Part.BUILDINGS_3D) -> show(layer, false)
            id == "building" || id.startsWith("atlas-building") -> {
                changed(Tint.BUILDING)?.let {
                    if (type == "fill") { paint.put("fill-color", it); paint.remove("fill-outline-color") }
                }
                show(layer, shows(Part.BUILDINGS))
                // Los estilos originales esconden la planta de los edificios al acercarse. Si se eligió su
                // color o se apagó el 3D, tiene que seguir a la vista.
                if (tweaks.has(Tint.BUILDING.name) || tweaks.has(Part.BUILDINGS_3D.name)) layer.remove("maxzoom")
            }
            id == "water_shore" -> if (tweaks.has(Tint.WATER.name)) paint.put("line-color", css(lighten(color(Tint.WATER))))
            id.startsWith("water") -> changed(Tint.WATER)?.let { paint.put(if (type == "line") "line-color" else "fill-color", it) }
            ROAD.containsMatchIn(id) -> restyleRoad(layer, id, paint)
            type == "fill" && GROUND_FILL.containsMatchIn(id) -> changed(Tint.GROUND)?.let { paint.put("fill-color", it) }
            type == "fill" && (id == "park" || id.startsWith("land")) -> {
                changed(Tint.PARK)?.let { paint.put("fill-color", it); paint.remove("fill-pattern"); paint.remove("fill-outline-color") }
                show(layer, shows(Part.PARKS))
            }
            id == "park_outline" -> show(layer, shows(Part.PARKS))
        }
    }

    private fun restyleRoad(layer: JSONObject, id: String, paint: JSONObject) {
        val tint = when {
            "casing" in id -> Tint.GROUND
            "rail" in id -> null
            "motorway" in id || "trunk" in id -> Tint.MAJOR
            "secondary" in id || id.endsWith("_link") -> Tint.AVENUE
            else -> Tint.ROAD
        }
        tint?.let { changed(it) }?.let { paint.put("line-color", it) }
        show(layer, shows(Part.ROADS))
        val width = paint.optJSONArray("line-width")
        if (roadWidth != 1f && "rail" !in id && width != null && width.optString(0) == "interpolate") {
            // ["interpolate", curva, ["zoom"], zoom, ancho, zoom, ancho, ...]
            for (i in 4 until width.length() step 2) (width.opt(i) as? Number)?.let { width.put(i, it.toDouble() * roadWidth) }
        }
    }

    private fun show(layer: JSONObject, visible: Boolean) {
        val layout = layer.optJSONObject("layout") ?: JSONObject().also { layer.put("layout", it) }
        if (!visible) layout.put("visibility", "none")
    }

    /** Los edificios crecen al acercarse: planos hasta el zoom 13,5 y con su altura completa desde el 15. */
    private fun extrusion() = JSONObject(
        """
        {"id":"buildings-3d","type":"fill-extrusion","source":"openmaptiles","source-layer":"building","minzoom":13,
         "paint":{"fill-extrusion-color":"${css(if (tweaks.has(Tint.BUILDING.name)) color(Tint.BUILDING) else Skin.building(world))}","fill-extrusion-opacity":0.94,
          "fill-extrusion-height":["interpolate",["linear"],["zoom"],13.5,0,15,["*",$buildingHeight,["coalesce",["get","render_height"],6]]],
          "fill-extrusion-base":["interpolate",["linear"],["zoom"],13.5,0,15,["*",$buildingHeight,["coalesce",["get","render_min_height"],0]]]}}
        """,
    )

    companion object {
        const val DEFAULT_HEIGHT = 1.5f
        private const val ROAD_WIDTH = "road_width"
        private const val BUILDING_HEIGHT = "building_height"
        private val ROAD = Regex("^(road|bridge|tunnel)_")
        private val GROUND_FILL = Regex("residential|track|hospital|school|aeroway")

        fun of(context: Context, world: World): Look {
            val saved = Prefs(context).tweaks(world)
            val tweaks = try { if (saved == null) JSONObject() else JSONObject(saved) } catch (_: org.json.JSONException) { JSONObject() }
            return Look(world, tweaks)
        }

        fun css(color: Int) = "#%06x".format(java.util.Locale.ROOT, color and 0xFFFFFF)

        private fun lighten(color: Int): Int {
            fun up(shift: Int) = ((color shr shift and 0xFF) * 0.65f + 255 * 0.35f).toInt() shl shift
            return up(16) or up(8) or up(0)
        }
    }
}
