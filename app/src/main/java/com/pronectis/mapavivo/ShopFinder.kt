package com.pronectis.mapavivo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/** Un negocio o lugar público del mapa. [name] puede venir vacío: en OpenStreetMap no siempre está cargado. */
data class Shop(val name: String, val subclass: String, val lat: Double, val lon: Double, val rank: Int = 0) {
    val group get() = ShopGroup.entries.firstOrNull { g -> g.kinds.any { subclass in it.types } }
    val type: String get() = TYPES[subclass] ?: group?.title ?: "Lugar"
    val title: String get() = name.ifBlank { type }

    /** Abre la ficha en Google Maps, buscando el nombre en ese punto. Si no está la app, va a la página. */
    fun openInGoogleMaps(context: Context): Boolean {
        val query = Uri.encode(title)
        val app = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?z=19&q=$query")).setPackage("com.google.android.apps.maps")
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/$query/@$lat,$lon,19z"))
        return listOf(app, web).any {
            try { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }
        }
    }

    private companion object {
        val TYPES: Map<String, String> = """
            restaurant=Restaurante;food_court=Patio de comidas;bbq=Parrilla;fast_food=Comida rápida;ice_cream=Heladería;cafe=Café;coffee=Café
            bar=Bar;nightclub=Boliche;pub=Pub;biergarten=Cervecería;kiosk=Kiosco;convenience=Kiosco o despensa;tobacco=Tabaquería
            confectionery=Golosinas;chocolate=Chocolatería;newsagent=Diarios y revistas;supermarket=Supermercado;greengrocer=Verdulería
            general=Almacén;wholesale=Mayorista;deli=Fiambrería;delicatessen=Fiambrería;frozen_food=Congelados;butcher=Carnicería
            bakery=Panadería;alcohol=Vinoteca;beverages=Bebidas;wine=Vinoteca;marketplace=Mercado;clothes=Ropa;boutique=Ropa
            bag=Bolsos;accessories=Accesorios;tailor=Sastrería;second_hand=Usados;fabric=Telas;shoes=Zapatería;jewelry=Joyería
            watches=Relojería;mall=Shopping;department_store=Gran tienda;toys=Juguetería;gift=Regalos;music=Música
            musical_instrument=Instrumentos musicales;art=Arte;antiques=Antigüedades;weapons=Armería;ticket=Boletería
            travel_agency=Agencia de viajes;charity=Tienda solidaria;sports=Artículos deportivos;outdoor=Aire libre
            electronics=Electrónica;computer=Computación;mobile_phone=Celulares;hifi=Audio;video=Video;video_games=Videojuegos
            camera=Fotografía;photo=Fotografía;books=Librería;stationery=Librería;copyshop=Fotocopias;hardware=Ferretería
            doityourself=Materiales;paint=Pinturería;furniture=Mueblería;interior_decoration=Decoración;carpet=Alfombras
            lamps=Iluminación;bed=Colchones;garden_centre=Vivero;florist=Florería;pet=Mascotas;bicycle=Bicicletería
            car=Concesionaria;motorcycle=Motos;hairdresser=Peluquería;beauty=Belleza;cosmetics=Cosmética;perfumery=Perfumería
            perfume=Perfumería;massage=Masajes;tattoo=Tatuajes;pharmacy=Farmacia;chemist=Perfumería y farmacia;clinic=Clínica
            doctors=Consultorio médico;hearing_aids=Audífonos;hospital=Hospital;dentist=Dentista;optician=Óptica
            veterinary=Veterinaria;bank=Banco;atm=Cajero automático;fuel=Estación de servicio;charging_station=Carga eléctrica
            car_repair=Taller mecánico;car_parts=Repuestos;bus_station=Terminal de colectivos;bus_stop=Parada de colectivo
            taxi=Parada de taxis;station=Estación;subway=Estación de subte;halt=Apeadero;ferry_terminal=Terminal de ferry;hotel=Hotel;hostel=Hostel
            motel=Motel;guest_house=Hospedaje;bed_and_breakfast=Hospedaje;chalet=Cabañas;camp_site=Camping
            caravan_site=Casas rodantes;theatre=Teatro;arts_centre=Centro cultural;cinema=Cine;museum=Museo;gallery=Galería
            monument=Monumento;library=Biblioteca;attraction=Atracción;viewpoint=Mirador;zoo=Zoológico;aquarium=Acuario
            theme_park=Parque de diversiones;sports_centre=Centro deportivo;stadium=Estadio;ice_rink=Pista de hielo
            golf_course=Cancha de golf;school=Escuela;college=Instituto;university=Universidad;kindergarten=Jardín de infantes
            townhall=Municipalidad;courthouse=Tribunales;police=Comisaría;post_office=Correo;fire_station=Bomberos
        """.trim().split(";", "\n").associate { it.trim().substringBefore('=') to it.trim().substringAfter('=') }
    }
}

/**
 * Qué negocios hay alrededor de un punto. La imagen del fondo no sabe qué tiene dibujado, así que se lee la misma
 * tesela del mapa de la que salió. Se baja recién al primer toque y queda guardada.
 */
object ShopFinder {
    private const val TILES = "https://tiles.openfreemap.org/planet"
    private const val Z = 14
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val ready = LruCache<Long, List<Shop>>(12)
    private var client: OkHttpClient? = null

    /** Negocios de la tesela que contiene el punto; [done] corre en el hilo principal y recibe null si no hay conexión. */
    fun near(context: Context, lat: Double, lon: Double, done: (List<Shop>?) -> Unit) {
        val n = 1 shl Z
        val x = floor((lon + 180) / 360 * n).toInt().coerceIn(0, n - 1)
        val y = floor((0.5 - ln(tan(PI / 4 + Math.toRadians(lat) / 2)) / (2 * PI)) * n).toInt().coerceIn(0, n - 1)
        val key = x.toLong() * n + y
        ready.get(key)?.let { done(it); return }
        val app = context.applicationContext
        worker.execute {
            val shops = try {
                OfflineMap.tile(app, Tile(Z, x, y))?.let { PoiTile.read(it, x, y, n) } ?: run {
                val http = client ?: OkHttpClient.Builder().cache(Cache(File(app.cacheDir, "teselas"), 20L * 1024 * 1024)).build().also { client = it }
                val template = JSONObject(String(get(http, TILES))).getJSONArray("tiles").getString(0)
                val url = template.replace("{z}", "$Z").replace("{x}", "$x").replace("{y}", "$y")
                PoiTile.read(get(http, url), x, y, n)
                }
            } catch (e: Exception) {
                Log.w("MapaVivo", "No se pudieron leer los negocios", e)
                null
            }
            shops?.let { ready.put(key, it) }
            main.post { done(shops) }
        }
    }

    private fun get(http: OkHttpClient, url: String): ByteArray = http.newCall(Request.Builder().url(url).build()).execute().use {
        if (!it.isSuccessful) throw java.io.IOException("HTTP ${it.code}")
        it.body!!.bytes()
    }
}

/** Lee la capa `poi` de una tesela vectorial (Mapbox Vector Tile, que es protobuf). */
private object PoiTile {
    private class Reader(val data: ByteArray, var at: Int = 0, val end: Int = data.size) {
        fun more() = at < end
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val byte = data[at++].toInt()
                result = result or ((byte and 0x7F).toLong() shl shift)
                if (byte >= 0) return result
                shift += 7
            }
        }
        fun block(): Reader { val size = varint().toInt(); return Reader(data, at, at + size).also { at += size } }
        fun text() = block().let { String(data, it.at, it.end - it.at) }
        fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> at += 8; 2 -> block(); 5 -> at += 4; else -> error("tipo $wire") } }
        /** Recorre los campos: [read] devuelve false si no le interesa el campo, y se saltea. */
        inline fun fields(read: Reader.(Int) -> Boolean) {
            while (more()) { val tag = varint().toInt(); if (!read(tag ushr 3)) skip(tag and 7) }
        }
    }

    fun read(tile: ByteArray, x: Int, y: Int, n: Int): List<Shop> {
        val found = mutableListOf<Shop>()
        Reader(tile).fields { field -> if (field == 3) { layer(block(), x, y, n, found); true } else false }
        return found
    }

    private fun layer(layer: Reader, x: Int, y: Int, n: Int, found: MutableList<Shop>) {
        var name = ""
        var extent = 4096
        val keys = mutableListOf<String>()
        val values = mutableListOf<Any?>()
        val features = mutableListOf<Reader>()
        layer.fields { field ->
            when (field) {
                1 -> name = text()
                2 -> features += block()
                3 -> keys += text()
                4 -> values += value(block())
                5 -> extent = varint().toInt()
                else -> return@fields false
            }
            true
        }
        if (name != "poi") return
        for (feature in features) {
            val tags = HashMap<String, Any?>()
            var point: Pair<Int, Int>? = null
            feature.fields { field ->
                when (field) {
                    2 -> block().run { while (more()) { val key = keys[varint().toInt()]; tags[key] = values[varint().toInt()] } }
                    4 -> block().run { varint(); point = zigzag(varint()) to zigzag(varint()) }
                    else -> return@fields false
                }
                true
            }
            val (px, py) = point ?: continue
            val subclass = tags["subclass"] as? String ?: continue
            val lon = (x + px.toDouble() / extent) / n * 360 - 180
            val lat = Math.toDegrees(atan(sinh(PI * (1 - 2 * (y + py.toDouble() / extent) / n))))
            found += Shop(tags["name"] as? String ?: "", subclass, lat, lon, (tags["rank"] as? Long)?.toInt() ?: 0)
        }
    }

    private fun value(value: Reader): Any? {
        var result: Any? = null
        value.fields { field ->
            when (field) {
                1 -> result = text()
                4, 5 -> result = varint()
                else -> return@fields false
            }
            true
        }
        return result
    }

    private fun zigzag(value: Long) = ((value ushr 1) xor -(value and 1)).toInt()
}
