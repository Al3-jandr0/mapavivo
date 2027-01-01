package com.pronectis.mapavivo

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Color
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** Un pedazo de mapa. En el nivel 14, el más detallado, mide unos 2 km de lado en Argentina. */
data class Tile(val z: Int, val x: Int, val y: Int)

/** Una zona guardada: un cuadrado de [km] para cada lado. */
data class Zone(val lat: Double, val lon: Double, val km: Int) {
    /** Las teselas que la cubren. En los niveles lejanos van también las vecinas, porque en la pantalla entra más que la zona. */
    fun tiles(): List<Tile> = (0..MAX_Z).flatMap { z ->
        val n = 1 shl z
        val dLat = km / 111.32
        val dLon = km / (111.32 * cos(Math.toRadians(lat)))
        val margin = if (z in 1..FAR_Z) 1 else 0
        val xs = (x(lon - dLon, n) - margin).coerceAtLeast(0)..(x(lon + dLon, n) + margin).coerceAtMost(n - 1)
        val ys = (y(lat + dLat, n) - margin).coerceAtLeast(0)..(y(lat - dLat, n) + margin).coerceAtMost(n - 1)
        val cx = x(lon, n)
        val cy = y(lat, n)
        // Del centro hacia afuera: si se corta, falta lo más lejano.
        xs.flatMap { x -> ys.map { y -> Tile(z, x, y) } }.sortedBy { maxOf(abs(it.x - cx), abs(it.y - cy)) }
    }

    fun toJson(): JSONObject = JSONObject().put("la", lat).put("lo", lon).put("km", km)

    companion object {
        const val MAX_Z = 14
        private const val FAR_Z = 11
        fun fromJson(o: JSONObject) = Zone(o.getDouble("la"), o.getDouble("lo"), o.getInt("km"))
        private fun x(lon: Double, n: Int) = floor((lon + 180) / 360 * n).toInt().coerceIn(0, n - 1)
        private fun y(lat: Double, n: Int) = floor((0.5 - ln(tan(PI / 4 + Math.toRadians(lat) / 2)) / (2 * PI)) * n).toInt().coerceIn(0, n - 1)
    }
}

/**
 * El mapa guardado en el teléfono, para verlo sin internet. Se guardan las teselas y no las imágenes, así sirven para
 * todos los estilos. Va fuera de la copia automática de Android, que tiene un tope de tamaño para toda la app.
 */
private class TileStore(context: Context) : SQLiteOpenHelper(context, context.noBackupFilesDir.resolve("mapa.db").path, null, 1) {
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tile (z INTEGER, x INTEGER, y INTEGER, data BLOB, at INTEGER, PRIMARY KEY (z, x, y))")
        db.execSQL("CREATE TABLE res (name TEXT PRIMARY KEY, data BLOB)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    /** Los datos comprimidos y de cuándo son. */
    fun tile(t: Tile): Pair<ByteArray, Long>? = query("SELECT data, at FROM tile WHERE z=? AND x=? AND y=?", t.z, t.x, t.y) { it.getBlob(0) to it.getLong(1) }
    fun near(t: Tile): Boolean = query("SELECT 1 FROM tile WHERE z=? AND x BETWEEN ? AND ? AND y BETWEEN ? AND ? LIMIT 1", t.z, t.x - 1, t.x + 1, t.y - 1, t.y + 1) { true } ?: false
    fun res(name: String): ByteArray? = query("SELECT data FROM res WHERE name=?", name) { it.getBlob(0) }
    fun size(): Long = query("SELECT COALESCE(SUM(LENGTH(data)), 0) FROM tile") { it.getLong(0) } ?: 0
    fun oldest(): Long? = query("SELECT MIN(at) FROM tile") { if (it.isNull(0)) null else it.getLong(0) }
    fun all(since: Long): Set<Tile> = readableDatabase.rawQuery("SELECT z, x, y FROM tile WHERE at >= $since", null).use { c ->
        HashSet<Tile>().apply { while (c.moveToNext()) add(Tile(c.getInt(0), c.getInt(1), c.getInt(2))) }
    }

    private fun <T> query(sql: String, vararg args: Any, read: (android.database.Cursor) -> T): T? = try {
        readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { if (it.moveToFirst()) read(it) else null }
    } catch (e: RuntimeException) { Log.w("MapaVivo", "No se pudo leer el mapa guardado", e); null }

    fun put(t: Tile, data: ByteArray) {
        writableDatabase.insertWithOnConflict("tile", null, ContentValues().apply { put("z", t.z); put("x", t.x); put("y", t.y); put("data", data); put("at", System.currentTimeMillis()) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun put(name: String, data: ByteArray) {
        writableDatabase.insertWithOnConflict("res", null, ContentValues().apply { put("name", name); put("data", data) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clear() {
        writableDatabase.execSQL("DELETE FROM tile")
        writableDatabase.execSQL("DELETE FROM res")
        writableDatabase.execSQL("VACUUM")
    }
}

/** Cómo va una descarga. */
class Progress(val done: Int, val total: Int, val bytes: Long)

/** Descarga zonas del mapa y responde con ellas los pedidos de MapLibre. */
object OfflineMap {
    private const val TAG = "MapaVivo"
    private const val HOST = "tiles.openfreemap.org"
    private const val INDEX = "planet"
    private const val ZONES = "zonas"
    private const val PENDING = "a-medias"
    private const val SPRITE = "sprites/ofm_f384/ofm"
    // Condiciones de OpenFreeMap para guardar mapas (openfreemap.org/tos): cada descarga la inicia la persona,
    // con hasta 3.000 teselas, 50 MB y 4 pedidos a la vez, y diciendo qué app es.
    private const val MAX_TILES = 2_900
    private const val MAX_BYTES = 48_000_000L
    private const val PARALLEL = 4
    private const val AGENT = "MapaVivo (Android)"
    /** Con conexión, lo guardado hace más de esto se vuelve a pedir. */
    private const val FRESH_MS = 30L * 24 * 60 * 60 * 1000

    private val main = Handler(Looper.getMainLooper())
    private val boss = Executors.newSingleThreadExecutor()
    private var store: TileStore? = null
    @Volatile private var stopped = false
    /** Solo en el hilo principal. */
    var progress: Progress? = null
        private set
    /** Por qué terminó mal la última descarga. */
    var problem: String? = null
        private set
    var changed: () -> Unit = { }

    @Synchronized private fun store(context: Context) = store ?: TileStore(context.applicationContext).also { store = it }

    private fun online(context: Context) = context.getSystemService(ConnectivityManager::class.java).activeNetwork != null
    fun metered(context: Context) = online(context) && context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    // --- Responder pedidos ---

    /** La tesela guardada, sin comprimir. */
    fun tile(context: Context, t: Tile): ByteArray? = store(context).tile(t)?.first?.let(::unzip)

    /** Atiende un pedido de MapLibre: con lo guardado si está, y si no con internet. Corre fuera del hilo principal. */
    fun answer(context: Context, chain: Interceptor.Chain): Response {
        val request = chain.request()
        val parts = request.url.pathSegments
        val store = store(context)
        // ConnectException y no otra: es de las que MapLibre vuelve a intentar.
        fun network(): Response {
            if (!online(context)) throw ConnectException("Sin conexión")
            return chain.proceed(request)
        }
        if (request.url.host == HOST && parts[0] == INDEX) {
            // La dirección de cada tesela lleva la versión del mapa, que cambia todas las semanas: lo guardado se busca sin ella.
            if (parts.size == 5) {
                val t = Tile(parts[2].toIntOrNull() ?: return network(), parts[3].toIntOrNull() ?: return network(), parts[4].substringBefore('.').toIntOrNull() ?: return network())
                val saved = store.tile(t)
                if (saved != null && System.currentTimeMillis() - saved.second < FRESH_MS) return reply(request, unzip(saved.first))
                return try { network() } catch (e: IOException) {
                    if (saved != null) reply(request, unzip(saved.first))
                    // En el borde de la zona guardada se ve lo que hay. Lejos de ella falla, y el fondo se queda con su última imagen.
                    else if (store.near(t)) reply(request, null) else throw e
                }
            }
            if (parts.size == 1) {
                val saved = store.res(INDEX)
                return try {
                    if (!online(context)) throw ConnectException("Sin conexión")
                    if (saved == null) chain.proceed(request)
                    else chain.withConnectTimeout(5, TimeUnit.SECONDS).withReadTimeout(5, TimeUnit.SECONDS).proceed(request)
                } catch (e: IOException) { reply(request, saved ?: throw e) }
            }
        }
        if (request.url.host == HOST && parts[0] == "sprites") store.res(parts.joinToString("/"))?.let { return reply(request, it) }
        return try { network() } catch (e: IOException) {
            // Sin esto, que falten el relieve o una letra rara dejaría sin dibujar todo el mapa.
            when {
                parts.last().endsWith(".png") && parts[0] != "sprites" -> reply(request, null)
                parts[0] == "fonts" -> reply(request, ByteArray(0))
                else -> throw e
            }
        }
    }

    /** [body] null es "acá no hay nada". Vence enseguida, para pedirlo de nuevo cuando vuelva la conexión. */
    private fun reply(request: Request, body: ByteArray?): Response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (body == null) 204 else 200).message("Guardado")
        .header("Cache-Control", "public, max-age=${if (body == null || body.isEmpty()) 30 else 86_400}")
        .body((body ?: ByteArray(0)).toResponseBody("application/octet-stream".toMediaType())).build()

    private fun unzip(data: ByteArray): ByteArray = if (data.isEmpty()) data else GZIPInputStream(data.inputStream()).use { it.readBytes() }
    private fun zip(data: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(data) } }.toByteArray()

    // --- Zonas ---

    class Saved(val zones: Int, val bytes: Long, val date: Long?, val pending: Boolean)

    /** Qué hay guardado; [done] corre en el hilo principal. */
    fun saved(context: Context, done: (Saved) -> Unit) = boss.execute {
        val store = store(context)
        val info = Saved(zones(store).size, store.size(), store.oldest(), store.res(PENDING) != null)
        main.post { done(info) }
    }

    private fun zones(store: TileStore): List<Zone> = try {
        store.res(ZONES)?.let { JSONArray(String(it)) }?.let { a -> (0 until a.length()).map { Zone.fromJson(a.getJSONObject(it)) } }.orEmpty()
    } catch (_: JSONException) { emptyList() }

    /** Suma [new] a lo guardado y baja lo que falte. Sin zonas nuevas, sigue lo que quedó a medias. */
    fun download(context: Context, new: List<Zone> = emptyList()) = run(context) { store ->
        val all = (zones(store) + new).distinct()
        store.put(ZONES, JSONArray(all.map { it.toJson() }).toString().toByteArray())
        0L
    }

    /** Vuelve a bajar todo, con las calles y los negocios de ahora. */
    fun refresh(context: Context) = run(context) { System.currentTimeMillis() }

    fun stop() { stopped = true }

    fun clear(context: Context) = boss.execute {
        try { store(context).clear() } catch (e: SQLiteException) { Log.w(TAG, "No se pudo borrar el mapa guardado", e) }
        main.post { problem = null; changed() }
    }

    /** [prepare] deja anotadas las zonas y dice desde cuándo tiene que ser una tesela para no bajarla otra vez. */
    private fun run(context: Context, prepare: (TileStore) -> Long) {
        if (progress != null) return
        val app = context.applicationContext
        stopped = false
        problem = null
        progress = Progress(0, 0, 0)
        changed()
        boss.execute {
            val error = try { fetch(app, prepare) } catch (e: Exception) {
                Log.w(TAG, "No se pudo bajar el mapa", e)
                if (e is SQLiteException) "No hay lugar para guardar el mapa." else "Se cortó la conexión. Lo que bajó quedó guardado."
            }
            main.post { progress = null; problem = error; changed() }
        }
    }

    private fun fetch(app: Context, prepare: (TileStore) -> Long): String? {
        val store = store(app)
        val since = prepare(store)
        store.put(PENDING, byteArrayOf(1))
        val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
        val bytes = AtomicLong()

        /** Lo bajado, siempre comprimido; vacío si en ese lugar no hay nada. */
        fun get(url: String): ByteArray {
            var last: IOException? = null
            repeat(3) { attempt ->
                if (attempt > 0) Thread.sleep(1_000L * attempt)
                try {
                    http.newCall(Request.Builder().url(url).header("User-Agent", AGENT).header("Accept-Encoding", "gzip").build()).execute().use {
                        if (it.code == 204 || it.code == 404) return ByteArray(0)
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val body = it.body!!.bytes()
                        bytes.addAndGet(body.size.toLong())
                        return if (it.header("Content-Encoding") == "gzip") body else if (body.isEmpty()) body else zip(body)
                    }
                } catch (e: IOException) { last = e }
            }
            throw last!!
        }

        val index = unzip(get("https://$HOST/$INDEX"))
        val template = JSONObject(String(index)).getJSONArray("tiles").getString(0)
        store.put(INDEX, index)
        listOf(".json", ".png", "@2x.json", "@2x.png").forEach { end -> store.put(SPRITE + end, unzip(get("https://$HOST/$SPRITE$end"))) }

        val wanted = zones(store).flatMap { it.tiles() }.distinct().sortedBy { it.z }
        val have = store.all(since)
        val missing = wanted.filter { it !in have }
        val batch = missing.take(MAX_TILES)
        val done = AtomicInteger()
        val next = AtomicInteger()
        var failure: Exception? = null
        fun tell() { val now = Progress(done.get(), batch.size, bytes.get()); main.post { if (progress != null) { progress = now; changed() } } }
        tell()
        val crew = (1..PARALLEL).map {
            Thread {
                while (!stopped && failure == null && bytes.get() < MAX_BYTES) {
                    val t = batch.getOrNull(next.getAndIncrement()) ?: break
                    try {
                        store.put(t, get(template.replace("{z}", "${t.z}").replace("{x}", "${t.x}").replace("{y}", "${t.y}")))
                    } catch (e: Exception) { failure = e; break }
                    if (done.incrementAndGet() % 5 == 0) tell()
                }
            }.apply { start() }
        }
        crew.forEach { it.join() }
        failure?.let { throw it }
        if (done.get() == missing.size) { store.writableDatabase.delete("res", "name=?", arrayOf(PENDING)); return null }
        return if (stopped) null else "Llegaste a los 50 MB que se pueden bajar por vez. Tocá Seguir para bajar lo que falta."
    }
}

/** Panel para guardar el mapa de tu zona. */
object OfflineSheet {
    private val DAY = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale("es"))
    fun mb(bytes: Long): String = "%.1f MB".format(Locale("es", "AR"), bytes / 1_000_000f)

    fun show(activity: Activity) {
        fun dp(value: Int) = Ui.dp(activity, value)
        fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }
        val prefs = Prefs(activity)
        var km = 10
        var places = true
        var paint: () -> Unit = { }
        Ui.sheet(activity, "Mapa sin internet", 0.7f, dim = true) { _, box ->
            val head = Ui.text(activity, "", 15f, Ui.MUTED)
            val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            box.addView(head)
            box.addView(body, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            var bar: View? = null
            var line: android.widget.TextView? = null

            fun running() {
                body.removeAllViews()
                line = Ui.text(activity, "", 15f, bold = true).also { body.addView(it, gap(16)) }
                bar = View(activity).apply { setBackgroundColor(Ui.PINK); pivotX = 0f; scaleX = 0f }
                body.addView(FrameLayout(activity).apply { setBackgroundColor(Ui.FIELD); addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)) }, LinearLayout.LayoutParams(Ui.MATCH, dp(8)).apply { topMargin = dp(10) })
                body.addView(Ui.text(activity, "Podés cerrar este panel: sigue bajando.", 13f, Ui.MUTED), gap(10))
                body.addView(Ui.wideButton(activity, "Frenar", Ui.FIELD, Color.WHITE) { OfflineMap.stop() }, gap(14))
            }

            fun idle(saved: OfflineMap.Saved) {
                bar = null
                body.removeAllViews()
                head.text = if (saved.bytes == 0L) "Guardá tu zona para ver el mapa aunque no tengas señal. Sirve para todos los estilos."
                    else "Guardado: ${mb(saved.bytes)}, del ${DAY.format(Instant.ofEpochMilli(saved.date ?: 0).atZone(ZoneId.systemDefault()))}." + if (saved.pending) " Quedó a medias." else ""
                OfflineMap.problem?.let { body.addView(Ui.text(activity, it, 14f, Ui.PINK), gap(10)) }
                if (saved.pending) body.addView(Ui.wideButton(activity, "Seguir", Ui.PINK, Ui.DARK) { OfflineMap.download(activity) }, gap(14))
                val fix = prefs.lastFix()
                if (fix == null) body.addView(Ui.text(activity, "Todavía no sé dónde estás: dale el permiso de ubicación y volvé.", 14f, Ui.PINK), gap(10))
                else {
                    body.addView(Ui.text(activity, "Alrededor de donde estás ahora", 13f, Ui.MUTED, bold = true), gap(16))
                    val sizes = listOf(5, 10, 25)
                    body.addView(Ui.chips(activity, sizes.map { "$it km" }, sizes.indexOf(km)) { km = sizes[it] }, gap(8))
                    val own = PlaceStore.all(activity)
                    if (own.isNotEmpty()) body.addView(Switch(activity).apply {
                        text = "También cerca de tus lugares"
                        Ui.lead(this, text)
                        textSize = 16f
                        setTextColor(Color.WHITE)
                        minHeight = dp(50)
                        isChecked = places
                        setOnCheckedChangeListener { _, on -> places = on }
                    }, gap(6))
                    if (OfflineMap.metered(activity)) body.addView(Ui.text(activity, "Estás usando datos móviles.", 13f, Ui.PINK), gap(8))
                    body.addView(Ui.wideButton(activity, if (saved.zones == 0) "Descargar" else "Sumar esta zona", if (saved.pending) Ui.FIELD else Ui.PINK, if (saved.pending) Color.WHITE else Ui.DARK) {
                        OfflineMap.download(activity, listOf(Zone(fix.first, fix.second, km)) + if (places) own.map { Zone(it.lat, it.lon, NEAR_KM) } else emptyList())
                    }, gap(12))
                }
                if (saved.bytes > 0) body.addView(Ui.actions(activity, listOf(
                    Ui.Action(R.drawable.l_download, "Actualizar", "Actualizar el mapa guardado") { OfflineMap.refresh(activity) },
                    Ui.Action(R.drawable.l_trash, "Borrar", "Borrar el mapa guardado", Ui.PINK) { OfflineMap.clear(activity) },
                )), gap(10))
            }

            paint = {
                val now = OfflineMap.progress
                if (now == null) OfflineMap.saved(activity) { if (OfflineMap.progress == null) idle(it) }
                else {
                    if (bar == null) running()
                    head.text = "Guardando tu zona."
                    line?.show(if (now.total == 0) "Empezando…" else "${now.done} de ${now.total} partes · ${mb(now.bytes)}")
                    bar?.scaleX = if (now.total == 0) 0f else now.done.toFloat() / now.total
                }
            }
            OfflineMap.changed = paint
            paint()
        }.setOnDismissListener { OfflineMap.changed = { } }
    }

    private const val NEAR_KM = 3
}
