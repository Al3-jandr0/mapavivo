package com.pronectis.mapavivo

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Cómo está el cielo. [night] es el dibujo de noche. */
enum class Sky(val title: String, val glyph: Int, val night: Int = glyph) {
    DESPEJADO("Despejado", R.drawable.l_sun, R.drawable.l_moon),
    ALGO_NUBLADO("Algo nublado", R.drawable.l_cloud_sun, R.drawable.l_cloud_moon),
    NUBLADO("Nublado", R.drawable.l_cloud),
    NEBLINA("Neblina", R.drawable.l_cloud_fog),
    LLOVIZNA("Llovizna", R.drawable.l_cloud_drizzle),
    LLUVIA("Lluvia", R.drawable.l_cloud_rain),
    NIEVE("Nieve", R.drawable.l_snowflake),
    TORMENTA("Tormenta", R.drawable.l_cloud_lightning);

    fun glyph(day: Boolean) = if (day) glyph else night

    /** Un código de ese cielo, para cuando se corrige a mano. */
    val code get() = when (this) { DESPEJADO -> 0; ALGO_NUBLADO -> 2; NUBLADO -> 3; NEBLINA -> 45; LLOVIZNA -> 53; LLUVIA -> 63; NIEVE -> 73; TORMENTA -> 95 }

    companion object {
        /** Los códigos de la Organización Meteorológica Mundial que usa Open-Meteo. */
        fun of(code: Int): Sky = when (code) {
            0, 1 -> DESPEJADO
            2 -> ALGO_NUBLADO
            3 -> NUBLADO
            45, 48 -> NEBLINA
            in 51..57 -> LLOVIZNA
            in 61..67, in 80..82 -> LLUVIA
            in 71..77, 85, 86 -> NIEVE
            in 95..99 -> TORMENTA
            else -> NUBLADO
        }

        /** Cuánta agua o nieve cae, de 0 a 1. */
        fun amount(code: Int): Float = when (code) {
            51, 56 -> 0.25f
            53 -> 0.32f
            55, 57 -> 0.4f
            61, 66, 71, 77, 80, 85 -> 0.5f
            63, 73, 81 -> 0.75f
            65, 67, 75, 82, 86, 96, 99 -> 1f
            95 -> 0.85f
            else -> 0f
        }
    }
}

/** El pronóstico para un punto erra seguido con las lluvias y tormentas sueltas: antes de mostrar que llueve ahora, se confirma. */
object RainCheck {
    private const val WET = 0.1
    /** Europeo, estadounidense, alemán y canadiense. */
    const val QUERY = "ecmwf_ifs025,ncep_gfs_seamless,icon_seamless,cmc_gem_seamless"

    /**
     * El código que queda. [water]: los milímetros del mismo pronóstico; [models]: los de cada modelo por separado.
     * Llueve si lo dice más de la mitad; sin al menos dos modelos, si el pronóstico trae agua. Si no llueve, el cielo sale de las nubes.
     */
    fun settle(code: Int, water: Double?, clouds: Double?, models: List<Double>): Int {
        if (Sky.amount(code) == 0f) return code
        val falls = if (models.size >= 2) models.count { it >= WET } * 2 > models.size else water == null || water >= WET
        return when {
            falls -> code
            clouds == null -> 3
            clouds < 25 -> 1
            clouds < 60 -> 2
            else -> 3
        }
    }

    /** Lo que dice cada modelo ahora. El que no cubre la zona viene vacío. */
    fun read(answer: JSONObject): List<Double> {
        val now = answer.optJSONObject("current") ?: return emptyList()
        return now.keys().asSequence().filter { it.startsWith("precipitation_") }.sorted().map { now.optDouble(it) }.filter { !it.isNaN() }.toList()
    }
}

/** El tiempo en una hora. [rain]: probabilidad de lluvia, en %. */
data class WeatherHour(val at: Long, val label: String, val temp: Int, val code: Int, val rain: Int, val day: Boolean) { val sky get() = Sky.of(code) }
data class WeatherDay(val date: LocalDate, val code: Int, val max: Int, val min: Int, val rain: Int) { val sky get() = Sky.of(code) }

/** El pronóstico tal como llegó. [at]: cuándo se pidió. */
class Forecast(val at: Long, val lat: Double, val lon: Double, val raw: JSONObject) {
    private val offset = ZoneOffset.ofTotalSeconds(raw.getInt("utc_offset_seconds"))
    private val current = raw.getJSONObject("current")
    val feels = current.getDouble("apparent_temperature").roundToInt()
    val humidity = current.getDouble("relative_humidity_2m").roundToInt()
    /** En km/h. */
    val wind = current.getDouble("wind_speed_10m").roundToInt()

    /** El cielo de ahora, ya confirmado. */
    private val code = RainCheck.settle(current.getInt("weather_code"), current.number("precipitation"), current.number("cloud_cover"),
        raw.optJSONArray(MODELS)?.let { a -> (0 until a.length()).map { a.getDouble(it) } } ?: emptyList())

    private fun JSONObject.number(name: String) = optDouble(name).takeIf { !it.isNaN() }

    val hours: List<WeatherHour> = raw.getJSONObject("hourly").let { h ->
        val times = h.getJSONArray("time")
        (0 until times.length()).mapNotNull { i ->
            // Alguna hora del final puede venir sin dato.
            if (h.getJSONArray("temperature_2m").isNull(i) || h.getJSONArray("weather_code").isNull(i)) return@mapNotNull null
            val time = LocalDateTime.parse(times.getString(i))
            WeatherHour(time.toEpochSecond(offset) * 1000, "%02d".format(Locale.ROOT, time.hour), h.getJSONArray("temperature_2m").getDouble(i).roundToInt(),
                h.getJSONArray("weather_code").getInt(i), h.getJSONArray("precipitation_probability").optInt(i), h.getJSONArray("is_day").optInt(i, 1) == 1)
        }
    }
    val days: List<WeatherDay> = raw.getJSONObject("daily").let { d ->
        val times = d.getJSONArray("time")
        (0 until times.length()).mapNotNull { i ->
            if (d.getJSONArray("temperature_2m_max").isNull(i) || d.getJSONArray("weather_code").isNull(i)) return@mapNotNull null
            WeatherDay(LocalDate.parse(times.getString(i)), d.getJSONArray("weather_code").getInt(i), d.getJSONArray("temperature_2m_max").getDouble(i).roundToInt(),
                d.getJSONArray("temperature_2m_min").getDouble(i).roundToInt(), d.getJSONArray("precipitation_probability_max").optInt(i))
        }
    }

    /** Lo de ahora. Si hace rato que no hay internet se usa lo que se esperaba para esta hora; pasado eso, nada. */
    fun now(time: Long): WeatherHour? {
        if (time - at in -CLOCK_SLIP..FRESH) return WeatherHour(at, "", current.getDouble("temperature_2m").roundToInt(), code, 0, current.optInt("is_day", 1) == 1)
        if (time < at || time - at > OLDEST) return null
        return hours.lastOrNull { it.at <= time && time - it.at < 3_600_000 }
    }

    fun next(time: Long, count: Int) = hours.filter { it.at > time - 3_600_000 }.take(count)

    fun toJson(): JSONObject = JSONObject().put("cuando", at).put("lat", lat).put("lon", lon).put("datos", raw)

    companion object {
        const val MODELS = "modelos"
        private const val CLOCK_SLIP = 60_000L
        const val FRESH = 75 * 60_000L
        private const val OLDEST = 12 * 60 * 60_000L
        fun fromJson(o: JSONObject) = Forecast(o.getLong("cuando"), o.getDouble("lat"), o.getDouble("lon"), o.getJSONObject("datos"))
    }
}

/**
 * El clima de donde estás, de Open-Meteo (datos CC BY 4.0; gratis para apps sin publicidad ni suscripción).
 * Se le manda la ubicación redondeada a un kilómetro más o menos, y solo se pide con el mapa a la vista.
 */
object Weather {
    private const val EVERY = 30 * 60_000L
    private const val RETRY = 5 * 60_000L
    private const val FIX_MS = 2 * 60 * 60_000L
    private const val FAR = 10_000f
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val http by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }
    private val watchers = LinkedHashSet<() -> Unit>()

    private var forecast: Forecast? = null
    private var loaded = false
    private var asking = false
    private var askedAt = 0L

    /** Un cielo para ver cómo queda en el mapa, mientras se lo elige; null: el real. */
    var preview: Sky? = null
        set(value) { if (field != value) { field = value; tell() } }

    private fun file(context: Context) = AtomicFile(File(context.applicationContext.filesDir, "clima.json"))

    fun watch(watcher: () -> Unit) { watchers += watcher }
    fun unwatch(watcher: () -> Unit) { watchers -= watcher }
    private fun tell() = watchers.toList().forEach { it() }

    /** Lo último que se sabe, también de antes de abrir la app. */
    fun last(context: Context): Forecast? {
        if (!loaded) {
            loaded = true
            forecast = try { Forecast.fromJson(JSONObject(String(file(context).readFully()))) }
            catch (_: IOException) { null } catch (_: JSONException) { null } catch (_: DateTimeException) { null }
        }
        return forecast
    }

    fun now(context: Context, prefs: Prefs): WeatherHour? {
        if (!prefs.weather) return null
        val now = last(context)?.now(System.currentTimeMillis()) ?: return null
        return fixed(prefs)?.let { now.copy(code = it.code) } ?: now
    }

    /** El cielo que se corrigió a mano, mientras dura. */
    fun fixed(prefs: Prefs): Sky? {
        val (name, until) = prefs.skyFixed?.split('|')?.takeIf { it.size == 2 } ?: return null
        if ((until.toLongOrNull() ?: 0) - System.currentTimeMillis() !in 1..FIX_MS) return null
        return Sky.entries.firstOrNull { it.name == name }
    }

    /** null vuelve al pronóstico. */
    fun fix(prefs: Prefs, sky: Sky?) {
        prefs.skyFixed = sky?.let { "${it.name}|${System.currentTimeMillis() + FIX_MS}" }
        tell()
    }

    /** Pide el clima si el que hay quedó viejo o de otro lugar. Se puede llamar seguido. */
    fun refresh(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.weather || asking) return
        val (lat, lon) = prefs.lastFix() ?: return
        val now = System.currentTimeMillis()
        val old = last(context)
        if (old != null && now - old.at in 0..EVERY && (MissionStore.meters(lat to lon, old.lat to old.lon) ?: 0f) < FAR) return
        if (now - askedAt in 0..RETRY) return
        asking = true
        askedAt = now
        val app = context.applicationContext
        worker.execute {
            val fresh = try { ask(lat, lon).also { save(app, it) } }
                catch (e: IOException) { Log.i("Clima", "Sin respuesta: $e"); null }
                catch (e: JSONException) { Log.w("Clima", "Respuesta rara", e); null }
                catch (e: DateTimeException) { Log.w("Clima", "Hora rara", e); null }
            main.post {
                asking = false
                if (fresh != null) { forecast = fresh; loaded = true; askedAt = 0 }
                tell()
            }
        }
    }

    /** ¿Hay un pedido en camino? */
    val busy get() = asking

    private fun ask(lat: Double, lon: Double): Forecast {
        fun round(value: Double) = "%.2f".format(Locale.ROOT, value)
        fun base() = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", round(lat)).addQueryParameter("longitude", round(lon))
        val url = base()
            .addQueryParameter("current", "temperature_2m,apparent_temperature,relative_humidity_2m,is_day,weather_code,wind_speed_10m,precipitation,cloud_cover")
            .addQueryParameter("hourly", "temperature_2m,weather_code,precipitation_probability,is_day")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")
            .addQueryParameter("timezone", "auto").addQueryParameter("forecast_days", "7").addQueryParameter("forecast_hours", "30").build()
        val raw = get(url)
        // Solo si dice que llueve: se pregunta a cada modelo. Si eso falla, alcanza con el agua del pronóstico.
        if (Sky.amount(raw.getJSONObject("current").getInt("weather_code")) > 0) try {
            val models = RainCheck.read(get(base().addQueryParameter("current", "precipitation").addQueryParameter("models", RainCheck.QUERY).build()))
            Log.i("Clima", "Lluvia según cada modelo: $models")
            raw.put(Forecast.MODELS, JSONArray(models))
        } catch (e: IOException) { Log.i("Clima", "Sin confirmar: $e") } catch (e: JSONException) { Log.w("Clima", "Modelos raros", e) }
        return Forecast(System.currentTimeMillis(), lat, lon, raw)
    }

    private fun get(url: HttpUrl): JSONObject = http.newCall(Request.Builder().url(url).header("User-Agent", OfflineMap.AGENT).build()).execute().use {
        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
        JSONObject(it.body!!.string())
    }

    private fun save(context: Context, forecast: Forecast) {
        val file = file(context)
        val out = try { file.startWrite() } catch (_: IOException) { return }
        try { out.write(forecast.toJson().toString().toByteArray()); file.finishWrite(out) } catch (_: IOException) { file.failWrite(out) }
    }
}
