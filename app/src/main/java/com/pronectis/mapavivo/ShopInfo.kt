package com.pronectis.mapavivo

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Lo que OpenStreetMap sabe de un negocio. Cada dato puede faltar. */
class ShopInfo(val address: String, private val tags: JSONObject) {
    val hours get() = tag("opening_hours")
    val phone get() = tag("phone", "phone:AR", "contact:phone", "contact:mobile", "mobile", "contact:whatsapp").substringBefore(";").trim()
    val about get() = tag("description:es", "description")

    /** Página o red social: qué es y su dirección. */
    val web: Pair<String, String>? get() =
        link(tag("website", "contact:website", "url"), "")?.let { "Página" to it }
            ?: link(tag("contact:instagram", "instagram"), "https://instagram.com/")?.let { "Instagram" to it }
            ?: link(tag("contact:facebook", "facebook"), "https://facebook.com/")?.let { "Facebook" to it }

    val cuisine get() = tag("cuisine").split(";").map { it.trim() }.filter { it.isNotEmpty() }.take(4)
        .joinToString(", ") { CUISINE[it] ?: it.replace('_', ' ') }.replaceFirstChar { it.uppercase() }

    val extras: List<String> get() = buildList {
        fun yes(name: String, vararg keys: String) { if (keys.any { tag(it) in YES }) add(name) }
        tag("stars").toFloatOrNull()?.toInt()?.takeIf { it in 1..5 }?.let { add(if (it == 1) "1 estrella" else "$it estrellas") }
        yes("Envíos", "delivery")
        yes("Para llevar", "takeaway")
        yes("Mesas afuera", "outdoor_seating")
        yes("Wi-Fi", "internet_access")
        yes("Opciones vegetarianas", "diet:vegetarian", "diet:vegan")
        yes("Tarjetas", "payment:cards", "payment:credit_cards", "payment:debit_cards", "payment:visa")
        yes("Cajero", "atm")
        yes("Accesible", "wheelchair")
    }

    val isEmpty get() = address.isEmpty() && hours.isEmpty() && phone.isEmpty() && web == null && cuisine.isEmpty() && extras.isEmpty() && about.isEmpty()

    private fun tag(vararg keys: String) = keys.firstNotNullOfOrNull { tags.optString(it).trim().ifEmpty { null } }.orEmpty()

    /** Lo cargó cualquiera: solo se abren páginas web. */
    private fun link(value: String, site: String): String? = when {
        value.isEmpty() -> null
        value.startsWith("https://", true) || value.startsWith("http://", true) -> value
        ":" in value || " " in value -> null
        site.isEmpty() -> "https://$value"
        "." in value && "/" in value -> "https://$value"
        else -> site + value.removePrefix("@")
    }

    fun toJson(): JSONObject = JSONObject().put("a", address).put("t", tags)

    companion object {
        fun fromJson(o: JSONObject) = ShopInfo(o.optString("a"), o.optJSONObject("t") ?: JSONObject())
        private val YES = setOf("yes", "only", "wlan", "designated", "limited")
        private val CUISINE = """
            pizza=pizza;burger=hamburguesas;regional=regional;argentinian=argentina;barbecue=parrilla;steak_house=carnes;grill=parrilla;italian=italiana
            pasta=pastas;chinese=china;japanese=japonesa;sushi=sushi;peruvian=peruana;mexican=mexicana;spanish=española;sandwich=sándwiches
            ice_cream=helados;coffee_shop=café;chicken=pollo;fish=pescado;seafood=mariscos;empanada=empanadas;vegetarian=vegetariana;vegan=vegana
            arab=árabe;lebanese=libanesa;korean=coreana;thai=tailandesa;indian=india;french=francesa;german=alemana;american=estadounidense
            international=internacional;asian=asiática;breakfast=desayunos;cake=tortas;dessert=postres;salad=ensaladas;local=local;mediterranean=mediterránea
            hot_dog=panchos;fries=papas fritas;juice=jugos;tea=té;donut=donas;bagel=bagels;kebab=kebab;tapas=tapas;wings=alitas;crepe=crepes
        """.trim().split(";", "\n").associate { it.trim().substringBefore("=") to it.trim().substringAfter("=") }
    }
}

/**
 * Busca los datos de un negocio en Nominatim, el buscador de OpenStreetMap. El mapa solo trae el nombre y el rubro.
 * Su servidor público pide un pedido por segundo como mucho, decir qué app es y guardar lo ya preguntado
 * (operations.osmfoundation.org/policies/nominatim). Se manda solo el punto y el nombre del negocio.
 */
object ShopLookup {
    sealed interface Answer
    class Found(val info: ShopInfo) : Answer
    data object Nothing : Answer
    data object Offline : Answer

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }
    private var last = 0L

    /** Lo que ya se preguntó, sin esperar. */
    fun saved(context: Context, shop: Shop): Answer? = try {
        store(context).getString(key(shop), null)?.let(::JSONObject)?.takeIf { System.currentTimeMillis() - it.getLong("w") < KEEP_MS }
            ?.let { o -> ShopInfo.fromJson(o).let { if (it.isEmpty) Nothing else Found(it) } }
    } catch (_: JSONException) { null }

    /** [wanted] se pregunta antes de salir a la red: si la ficha ya se cerró, no hace falta. */
    fun find(context: Context, shop: Shop, wanted: () -> Boolean, done: (Answer) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            if (!wanted()) return@execute
            val answer = try {
                val info = ask(shop)
                save(app, shop, info)
                if (info.isEmpty) Nothing else Found(info)
            } catch (e: IOException) { Log.i("ShopInfo", "Sin respuesta: $e"); Offline }
            catch (e: JSONException) { Log.w("ShopInfo", "Respuesta rara", e); Offline }
            main.post { done(answer) }
        }
    }

    private fun ask(shop: Shop): ShopInfo {
        val near = get(base("reverse").addQueryParameter("lat", round(shop.lat)).addQueryParameter("lon", round(shop.lon))
            .addQueryParameter("zoom", "18").addQueryParameter("layer", "poi").build()) as? JSONObject
        if (near != null && matches(shop, near)) return ShopInfo(address(near, true), near.optJSONObject("extratags") ?: JSONObject())
        if (shop.name.isNotBlank()) {
            val box = "${round(shop.lon - REACH)},${round(shop.lat + REACH)},${round(shop.lon + REACH)},${round(shop.lat - REACH)}"
            val list = get(base("search").addQueryParameter("q", shop.name).addQueryParameter("viewbox", box)
                .addQueryParameter("bounded", "1").addQueryParameter("limit", "5").build()) as? JSONArray
            for (i in 0 until (list?.length() ?: 0)) {
                val hit = list!!.getJSONObject(i)
                if (matches(shop, hit)) return ShopInfo(address(hit, true), hit.optJSONObject("extratags") ?: JSONObject())
            }
        }
        // De lo que hay al lado sirve la calle, no el número.
        return ShopInfo(if (near != null && metres(shop, near) < NEXT_DOOR) address(near, false) else "", JSONObject())
    }

    /** ¿Es el mismo negocio? Por el nombre o, si no tiene, por el rubro, y siempre al lado del punto. */
    private fun matches(shop: Shop, o: JSONObject): Boolean {
        if (metres(shop, o) > SAME) return false
        if (shop.name.isBlank()) return o.optString("type") == shop.subclass
        fun plain(s: String) = App.plain(s).filter { it.isLetterOrDigit() }
        val want = plain(shop.name)
        val names = listOf(o.optString("name"), o.optJSONObject("namedetails")?.optString("name").orEmpty()).map(::plain).filter { it.isNotEmpty() }
        return want.isNotEmpty() && names.any { it == want || (minOf(it.length, want.length) >= 4 && (want in it || it in want)) }
    }

    private fun metres(shop: Shop, o: JSONObject): Float {
        val lat = o.optString("lat").toDoubleOrNull() ?: return Float.MAX_VALUE
        val lon = o.optString("lon").toDoubleOrNull() ?: return Float.MAX_VALUE
        return MissionStore.meters(shop.lat to shop.lon, lat to lon) ?: Float.MAX_VALUE
    }

    private fun address(o: JSONObject, exact: Boolean): String {
        val a = o.optJSONObject("address") ?: return ""
        fun first(vararg keys: String) = keys.firstNotNullOfOrNull { a.optString(it).ifEmpty { null } }
        val street = first("road", "pedestrian", "footway", "square") ?: return ""
        val number = if (exact) first("house_number") else null
        val town = first("suburb", "town", "village", "city_district", "city")
        return listOfNotNull(if (number == null) street else "$street $number", town).joinToString(", ")
    }

    private fun base(path: String) = "https://nominatim.openstreetmap.org/$path".toHttpUrl().newBuilder()
        .addQueryParameter("format", "jsonv2").addQueryParameter("extratags", "1").addQueryParameter("addressdetails", "1").addQueryParameter("accept-language", "es")

    private fun get(url: HttpUrl): Any? {
        val wait = last + SPACING_MS - System.currentTimeMillis()
        if (wait in 1..SPACING_MS) Thread.sleep(wait)
        try {
            http.newCall(Request.Builder().url(url).header("User-Agent", OfflineMap.AGENT).build()).execute().use {
                if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                return JSONTokener(it.body!!.string()).nextValue()
            }
        } finally { last = System.currentTimeMillis() }
    }

    private fun round(value: Double) = "%.5f".format(java.util.Locale.ROOT, value)
    private fun key(shop: Shop) = "${round(shop.lat)},${round(shop.lon)},${shop.name}"
    private fun store(context: Context) = context.getSharedPreferences("negocios", Context.MODE_PRIVATE)

    private fun save(context: Context, shop: Shop, info: ShopInfo) {
        val store = store(context)
        val edit = store.edit()
        // Se vacía de vez en cuando en lugar de llevar la cuenta de cuál es la más vieja.
        if (store.all.size >= MAX_SAVED) edit.clear()
        edit.putString(key(shop), info.toJson().put("w", System.currentTimeMillis()).toString()).apply()
    }

    private const val SPACING_MS = 1_200L
    private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000
    private const val MAX_SAVED = 400
    /** Medio lado del cuadro donde se busca por nombre, en grados: unos 150 m. */
    private const val REACH = 0.0015
    private const val SAME = 120f
    private const val NEXT_DOOR = 60f
}
