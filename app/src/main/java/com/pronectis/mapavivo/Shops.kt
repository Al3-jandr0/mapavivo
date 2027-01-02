package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.SymbolLayer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow

/** Un ícono de negocio y los valores de `subclass` de OpenMapTiles que lo usan. */
class ShopKind(val glyph: Int, types: String) {
    val types: List<String> = types.split(" ")
    private var day = 0
    private var night = 0
    var imageId = ""
        private set

    fun color(world: World) = Skin.tone(world, day, night)

    internal fun join(group: ShopGroup, index: Int) {
        day = group.color
        night = group.nightColor
        imageId = "negocio-${group.name}-$index"
    }
}

/**
 * Negocios y lugares públicos que ya vienen en el mapa (OpenStreetMap), agrupados para prenderlos o apagarlos.
 * Cada grupo tiene un color claro y otro más vivo para la paleta nocturna, donde los claros encandilan; y adentro cada rubro su silueta. La primera es la que representa al grupo.
 */
enum class ShopGroup(val title: String, val color: Int, val nightColor: Int, vararg val kinds: ShopKind) {
    COMIDA("Restaurantes y comida", 0xFFD9E6FA.toInt(), 0xFFFF9C54.toInt(),
        ShopKind(R.drawable.g_silverware, "restaurant food_court bbq"),
        ShopKind(R.drawable.g_hamburger, "fast_food"),
        ShopKind(R.drawable.g_icecream, "ice_cream"),
    ),
    CAFES("Cafés y bares", 0xFFC3D4F5.toInt(), 0xFFC98BFF.toInt(),
        ShopKind(R.drawable.g_coffee, "cafe coffee"),
        ShopKind(R.drawable.g_cocktail, "bar nightclub"),
        ShopKind(R.drawable.g_beer, "pub biergarten"),
    ),
    KIOSCOS("Kioscos", 0xFFFFE58A.toInt(), 0xFFFFD84A.toInt(),
        ShopKind(R.drawable.g_candy, "kiosk convenience tobacco confectionery chocolate"),
        ShopKind(R.drawable.g_book, "newsagent"),
    ),
    ALMACENES("Supermercados y almacenes", 0xFFB9EDB9.toInt(), 0xFF7EDB6E.toInt(),
        ShopKind(R.drawable.g_basket, "supermarket greengrocer general wholesale deli delicatessen frozen_food"),
        ShopKind(R.drawable.g_meat, "butcher"),
        ShopKind(R.drawable.g_bread, "bakery"),
        ShopKind(R.drawable.g_bottle, "alcohol beverages wine"),
        ShopKind(R.drawable.g_kiosk, "marketplace"),
    ),
    ROPA("Ropa y calzado", 0xFFFFD3CC.toInt(), 0xFFFF93A8.toInt(),
        ShopKind(R.drawable.g_shirt, "clothes boutique bag accessories tailor second_hand fabric"),
        ShopKind(R.drawable.g_shoe, "shoes"),
        ShopKind(R.drawable.g_gem, "jewelry watches"),
    ),
    TIENDAS("Otras tiendas", 0xFFDCD0FF.toInt(), 0xFF8FA2FF.toInt(),
        ShopKind(R.drawable.g_bag, "mall department_store toys gift music musical_instrument art antiques " +
            "weapons ticket travel_agency charity sports outdoor"),
        ShopKind(R.drawable.g_phone, "electronics computer mobile_phone hifi video video_games"),
        ShopKind(R.drawable.g_camera, "camera photo"),
        ShopKind(R.drawable.g_book, "books stationery copyshop"),
        ShopKind(R.drawable.g_tools, "hardware doityourself paint"),
        ShopKind(R.drawable.g_sofa, "furniture interior_decoration carpet lamps bed"),
        ShopKind(R.drawable.g_flower, "garden_centre florist"),
        ShopKind(R.drawable.g_paw, "pet"),
        ShopKind(R.drawable.g_bike, "bicycle"),
        ShopKind(R.drawable.g_car, "car motorcycle"),
    ),
    BELLEZA("Peluquerías y belleza", 0xFFFFC2DE.toInt(), 0xFFFF6FC4.toInt(),
        ShopKind(R.drawable.g_scissors, "hairdresser"),
        ShopKind(R.drawable.g_lipstick, "beauty cosmetics perfumery perfume massage"),
        ShopKind(R.drawable.g_needle, "tattoo"),
    ),
    SALUD("Farmacias y salud", 0xFFFFB3AD.toInt(), 0xFFFF6161.toInt(),
        ShopKind(R.drawable.g_medicine, "pharmacy chemist clinic doctors hearing_aids"),
        ShopKind(R.drawable.g_hospital, "hospital"),
        ShopKind(R.drawable.g_tooth, "dentist"),
        ShopKind(R.drawable.g_glasses, "optician"),
        ShopKind(R.drawable.g_paw, "veterinary"),
    ),
    PLATA("Bancos y cajeros", 0xFF74DC74.toInt(), 0xFF2FC79A.toInt(),
        ShopKind(R.drawable.g_bank, "bank"),
        ShopKind(R.drawable.g_cash, "atm"),
    ),
    AUTOS("Nafta y talleres", 0xFFC9CED8.toInt(), 0xFFC9CED8.toInt(),
        ShopKind(R.drawable.g_fuel, "fuel charging_station"),
        ShopKind(R.drawable.g_wrench, "car_repair car_parts"),
    ),
    TRANSPORTE("Transporte", 0xFFFFFFFF.toInt(), 0xFF7C93AD.toInt(),
        ShopKind(R.drawable.g_bus, "bus_station bus_stop"),
        ShopKind(R.drawable.g_taxi, "taxi"),
        ShopKind(R.drawable.g_train, "station halt subway"),
        ShopKind(R.drawable.g_ferry, "ferry_terminal"),
    ),
    HOTELES("Hoteles y campings", 0xFFA9E6EA.toInt(), 0xFF3FD0E0.toInt(),
        ShopKind(R.drawable.g_bed, "hotel hostel motel guest_house bed_and_breakfast chalet"),
        ShopKind(R.drawable.g_tent, "camp_site caravan_site"),
    ),
    PASEOS("Paseos y cultura", 0xFFFFCB94.toInt(), 0xFFB6E04A.toInt(),
        ShopKind(R.drawable.g_masks, "theatre arts_centre"),
        ShopKind(R.drawable.g_movie, "cinema"),
        ShopKind(R.drawable.g_museum, "museum gallery monument"),
        ShopKind(R.drawable.g_book, "library"),
        ShopKind(R.drawable.g_camera, "attraction viewpoint"),
        ShopKind(R.drawable.g_paw, "zoo aquarium"),
        ShopKind(R.drawable.g_star, "theme_park"),
    ),
    DEPORTE("Clubes y deporte", 0xFF97A5E8.toInt(), 0xFF4F9BFF.toInt(),
        ShopKind(R.drawable.g_dumbbell, "sports_centre"),
        ShopKind(R.drawable.g_soccer, "stadium ice_rink"),
        ShopKind(R.drawable.g_golf, "golf_course"),
    ),
    ESTUDIO("Escuelas", 0xFFF0DDB8.toInt(), 0xFFD9A679.toInt(),
        ShopKind(R.drawable.g_school, "school college university kindergarten"),
    ),
    SERVICIOS("Servicios públicos", 0xFFE8E8EC.toInt(), 0xFFF5F5FA.toInt(),
        ShopKind(R.drawable.g_cityhall, "townhall courthouse"),
        ShopKind(R.drawable.g_police, "police"),
        ShopKind(R.drawable.g_mail, "post_office"),
        ShopKind(R.drawable.g_fire, "fire_station"),
    ),
    ;

    init { kinds.forEachIndexed { i, kind -> kind.join(this, i) } }

    companion object {
        const val ICON_DP = 27f
        const val LAYER = "negocios"
        const val MIN_ZOOM = 14

        /** Tamaño del ícono según el zoom: el mismo que calcula la capa del estilo. */
        fun iconScale(zoom: Double): Float = when {
            zoom < 16 -> 0.65f + 0.25f * ((zoom - 14) / 2).coerceIn(0.0, 1.0).toFloat()
            else -> 0.9f + 0.2f * ((zoom - 16) / 2).coerceIn(0.0, 1.0).toFloat()
        }

        fun kindOf(subclass: String): ShopKind? = entries.firstNotNullOfOrNull { g -> g.kinds.firstOrNull { subclass in it.types } }

        /** Todos los íconos ya dibujados, por el nombre con que los pide el estilo. */
        fun images(context: Context, world: World): Map<String, Bitmap> {
            val icons = Icons(context)
            return entries.flatMap { it.kinds.asList() }.associate { it.imageId to icons.shop(it, ICON_DP, world) }
        }

        fun image(context: Context, id: String, world: World): Bitmap? =
            entries.flatMap { it.kinds.asList() }.firstOrNull { it.imageId == id }?.let { Icons(context).shop(it, ICON_DP, world) }

        /** Qué negocios se dibujan: los rubros de [groups] sin [hidden] y, con [near], solo los de alrededor. */
        fun filter(groups: List<ShopGroup>, hidden: Set<String>, near: Near?): JSONArray {
            val types = groups.flatMap { g -> g.kinds.flatMap { it.types } } - hidden
            val kinds = JSONArray().put("in").put(JSONArray().put("get").put("subclass")).put(JSONArray().put("literal").put(JSONArray(types)))
            if (near == null) return kinds
            val center = JSONObject().put("type", "Point").put("coordinates", JSONArray().put(near.lon).put(near.lat))
            return JSONArray().put("all").put(kinds).put(JSONArray().put("<").put(JSONArray().put("distance").put(center)).put(near.meters))
        }

        /** Capa del estilo con los íconos de [groups]; los nombres aparecen recién al acercarse. */
        fun layer(groups: List<ShopGroup>, font: Any, textColor: String, haloColor: String, names: Boolean, hidden: Set<String>, near: Near?): JSONObject {
            val kinds = groups.flatMap { it.kinds.asList() }.map { it to (it.types - hidden) }.filter { (_, types) -> types.isNotEmpty() }
            val image = JSONArray().put("match").put(JSONArray().put("get").put("subclass"))
            kinds.forEach { (kind, types) -> image.put(JSONArray(types)).put(kind.imageId) }
            image.put("")
            val layout = JSONObject(
                """
                {"icon-size":["interpolate",["linear"],["zoom"],14,0.65,16,0.9,18,1.1],"icon-padding":["interpolate",["linear"],["zoom"],14,10,16,5,17.5,1],
                 "symbol-sort-key":["get","rank"],"text-field":["step",["zoom"],"",16,["coalesce",["get","name"],""]],
                 "text-size":11,"text-anchor":"top","text-offset":[0,1.3],"text-optional":true,"text-max-width":8}
                """,
            ).put("icon-image", image).put("text-font", font)
            if (!names) layout.put("text-field", "")
            return JSONObject().put("id", LAYER).put("type", "symbol").put("source", "openmaptiles").put("source-layer", "poi")
                .put("minzoom", MIN_ZOOM)
                .put("filter", filter(groups, hidden, near))
                .put("layout", layout)
                .put("paint", JSONObject().put("text-color", textColor).put("text-halo-color", haloColor).put("text-halo-width", 1.3))
        }
    }
}

/** Hasta dónde se ven los negocios: [part] del alto de la pantalla y nunca más de [max] metros. Así una ciudad grande no llena el mapa. */
enum class ShopReach(val title: String, val part: Double, val max: Double) {
    CERCA("Cerca", 0.28, 400.0),
    NORMAL("Normal", 0.5, 900.0),
    TODO("Todo el mapa", 0.0, 0.0),
}

/** El círculo del mapa donde se muestran negocios. */
class Near(val lat: Double, val lon: Double, val meters: Double, val zoom: Double) {
    fun has(shop: Shop) = (MissionStore.meters(lat to lon, shop.lat to shop.lon) ?: 0f) < meters

    companion object {
        /** Alrededor de donde mira la cámara; null si se eligió verlos todos. */
        fun of(context: Context, lat: Double, lon: Double, zoom: Double): Near? {
            val reach = Prefs(context).shopReach
            if (reach == ShopReach.TODO) return null
            val screen = context.resources.displayMetrics.run { maxOf(heightPixels, widthPixels) / density }
            val metersPerDp = 40_075_016.0 * cos(Math.toRadians(lat)) / (512 * 2.0.pow(zoom))
            return Near(lat, lon, (screen * reach.part * metersPerDp).coerceAtMost(reach.max), zoom)
        }
    }
}

/** En un mapa que se mueve, hace que los negocios acompañen a la cámara. */
class ShopView(private val context: Context, val map: MapLibreMap) {
    private var shown: Near? = null
    private var at = 0L

    init {
        map.addOnCameraMoveListener { follow(FAR) }
        map.addOnCameraIdleListener { follow(CLOSE) }
    }

    private fun near() = map.cameraPosition.let { c -> c.target?.let { Near.of(context, it.latitude, it.longitude, c.zoom) } }

    /** El estilo ya viene con los negocios de alrededor. */
    fun style(world: World): Style.Builder = MapRenderer.styleFor(context, world, near().also { shown = it }).also { fogTurn = Fog.turn }

    /** Cambió lo elegido en [Transit]: se actualiza sin volver a cargar el mapa. */
    fun transit() { map.style?.let { Transit.update(context, it) } }

    private var fogTurn = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Si se destapó algo, lo muestra. */
    fun fog() {
        if (fogTurn == Fog.turn || !Prefs(context).fog) return
        val style = map.style ?: return
        fogTurn = Fog.turn
        worker.execute { val data = Fog.data(context); main.post { Fog.update(style, data) } }
    }

    /** Cambia los negocios si la cámara se alejó más de [part] del círculo. Cada cambio obliga a acomodar íconos, así que va de a saltos. */
    private fun follow(part: Double) {
        val old = shown ?: return
        val new = near() ?: return
        val moved = (MissionStore.meters(old.lat to old.lon, new.lat to new.lon) ?: 0f) / old.meters
        val now = SystemClock.uptimeMillis()
        if ((moved < part && abs(new.zoom - old.zoom) < part) || (part == FAR && now - at < EVERY_MS)) return
        val layer = map.style?.getLayerAs<SymbolLayer>(ShopGroup.LAYER) ?: return
        layer.setFilter(Expression.raw(ShopGroup.filter(Prefs(context).shopGroups(), emptySet(), new).toString()))
        shown = new
        at = now
    }

    private companion object {
        val worker: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        const val FAR = 0.35
        const val CLOSE = 0.08
        const val EVERY_MS = 350
    }
}
