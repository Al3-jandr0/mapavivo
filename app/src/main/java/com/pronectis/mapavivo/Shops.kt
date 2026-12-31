package com.pronectis.mapavivo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.json.JSONArray
import org.json.JSONObject

/**
 * Negocios y lugares públicos que ya vienen en el mapa (OpenStreetMap), agrupados para darles un ícono.
 * Los nombres de [types] son los valores de `subclass` de OpenMapTiles.
 */
enum class ShopGroup(val title: String, val icon: String, val color: Int, types: String) {
    COMIDA("Restaurantes y comida", "🍔", 0xFFEF8A2B.toInt(), "restaurant fast_food food_court bbq ice_cream"),
    CAFES("Cafés y bares", "☕", 0xFF8B5E3C.toInt(), "cafe coffee bar pub biergarten nightclub"),
    KIOSCOS("Kioscos", "🍬", 0xFFE8C21F.toInt(), "kiosk convenience newsagent tobacco confectionery chocolate"),
    ALMACENES("Supermercados y almacenes", "🛒", 0xFF3DB26B.toInt(),
        "supermarket greengrocer butcher bakery deli delicatessen general wholesale alcohol beverages wine frozen_food marketplace"),
    ROPA("Ropa y calzado", "👕", 0xFFFF5EA8.toInt(), "clothes shoes boutique bag accessories tailor jewelry watches second_hand fabric"),
    TIENDAS("Otras tiendas", "🎁", 0xFF7B5CE0.toInt(),
        "mall department_store electronics computer mobile_phone hifi camera photo video video_games books stationery copyshop toys gift " +
            "hardware doityourself paint furniture interior_decoration carpet lamps bed garden_centre florist pet sports outdoor bicycle " +
            "motorcycle car music musical_instrument art antiques weapons ticket travel_agency charity"),
    BELLEZA("Peluquerías y belleza", "💇", 0xFFE0569B.toInt(), "hairdresser beauty cosmetics perfumery perfume massage tattoo"),
    SALUD("Farmacias y salud", "💊", 0xFFE2483D.toInt(), "pharmacy chemist hospital clinic doctors dentist optician hearing_aids veterinary"),
    PLATA("Bancos y cajeros", "💵", 0xFF4FA36B.toInt(), "bank atm"),
    AUTOS("Nafta y talleres", "⛽", 0xFF5C6B7A.toInt(), "fuel charging_station car_repair car_parts"),
    TRANSPORTE("Transporte", "🚌", 0xFF3D9BE9.toInt(), "bus_station bus_stop taxi station halt ferry_terminal"),
    HOTELES("Hoteles y campings", "🛏", 0xFF2FB8C9.toInt(), "hotel hostel motel guest_house bed_and_breakfast chalet camp_site caravan_site"),
    PASEOS("Paseos y cultura", "🎭", 0xFFC24BE0.toInt(),
        "cinema theatre museum attraction viewpoint arts_centre gallery library monument zoo theme_park aquarium"),
    DEPORTE("Clubes y deporte", "⚽", 0xFF6FA83A.toInt(), "sports_centre stadium golf_course ice_rink"),
    ESTUDIO("Escuelas", "🎓", 0xFF5C6BC0.toInt(), "school college university kindergarten"),
    SERVICIOS("Servicios públicos", "🏛", 0xFF8A8F9C.toInt(), "police townhall post_office fire_station courthouse"),
    ;

    val types: List<String> = types.split(" ")
    val imageId get() = "negocio-$name"

    /** Redondel de color con el ícono, para que se distinga sobre cualquier paleta. */
    fun image(density: Float): Bitmap {
        val size = (28 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.density = (density * 160).toInt()
        val canvas = Canvas(bitmap)
        val c = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        canvas.drawCircle(c, c, c - density, paint)
        paint.color = color
        canvas.drawCircle(c, c, c - 2.5f * density, paint)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 14 * density
        canvas.drawText(icon, c, c - (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f, paint)
        return bitmap
    }

    companion object {
        fun byImage(id: String): ShopGroup? = entries.firstOrNull { it.imageId == id }

        /** Capa del estilo con los íconos de [groups]; los nombres aparecen recién al acercarse. */
        fun layer(groups: List<ShopGroup>, font: Any, textColor: String, haloColor: String): JSONObject {
            val image = JSONArray().put("match").put(JSONArray().put("get").put("subclass"))
            groups.forEach { image.put(JSONArray(it.types)).put(it.imageId) }
            image.put("")
            val layout = JSONObject(
                """
                {"icon-size":["interpolate",["linear"],["zoom"],14,0.6,16,0.85,18,1.1],"icon-padding":1,
                 "symbol-sort-key":["get","rank"],"text-field":["step",["zoom"],"",16,["coalesce",["get","name"],""]],
                 "text-size":11,"text-anchor":"top","text-offset":[0,1.3],"text-optional":true,"text-max-width":8}
                """,
            ).put("icon-image", image).put("text-font", font)
            return JSONObject().put("id", "negocios").put("type", "symbol").put("source", "openmaptiles").put("source-layer", "poi")
                .put("minzoom", 14)
                .put("filter", JSONArray().put("in").put(JSONArray().put("get").put("subclass"))
                    .put(JSONArray().put("literal").put(JSONArray(groups.flatMap { it.types }))))
                .put("layout", layout)
                .put("paint", JSONObject().put("text-color", textColor).put("text-halo-color", haloColor).put("text-halo-width", 1.3))
        }
    }
}
