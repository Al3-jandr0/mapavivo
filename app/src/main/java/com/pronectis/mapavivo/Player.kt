package com.pronectis.mapavivo

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Las estadísticas de la ficha. El nombre se puede cambiar desde la app: lo que se guarda es [name]. */
enum class Stat(val title: String, val from: String, val glyph: Int, private val tone: () -> Int) {
    FUERZA("Fuerza", "Gimnasio, en Entrenar", R.drawable.l_dumbbell, { MiniUi.PINK }),
    RESISTENCIA("Resistencia", "Correr, caminar y bici, en Entrenar", R.drawable.l_run, { MiniUi.PINK }),
    CONCENTRACION("Concentración", "Estudiar, leer, trabajo enfocado", R.drawable.l_book_open, { Skin.now.third }),
    CARISMA("Carisma", "Amigos, familia, citas, llamadas", R.drawable.l_users, { MiniUi.ORANGE }),
    CALLE("Calle", "Trámites, mandados y zonas nuevas", R.drawable.l_map, { MiniUi.ORANGE }),
    ;

    val color get() = tone()

    companion object {
        /** La que mejora una misión si no se elige otra: es la de los mandados. */
        val DEFAULT = CALLE
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** El rango sale del respeto. [color] es el marco de la ficha. */
enum class Rank(val title: String, val respect: Int, private val tone: () -> Int) {
    RECIEN_LLEGADO("Recién llegado", 0, { MiniUi.LILAC }),
    CARA_CONOCIDA("Cara conocida", 500, { Skin.mix(MiniUi.LILAC, Skin.now.third, 0.5f) }),
    CONOCIDO("Conocido en el barrio", 2_000, { Skin.now.third }),
    PESADO("Pesado de la zona", 5_000, { Skin.now.soft }),
    DUENO("Dueño de la noche", 10_000, { MiniUi.PINK }),
    LEYENDA("Leyenda de Leonida", 20_000, { MiniUi.ORANGE }),
    ;

    val color get() = tone()
    val next get() = entries.getOrNull(ordinal + 1)

    companion object { fun of(respect: Int) = entries.last { respect >= it.respect } }
}

/** Cuánto paga cada cosa. Cambiar esto no toca lo ya ganado: cada pago queda escrito en [Gain]. */
object Pay {
    fun mission(priority: Int) = when (priority) {
        1 -> 10
        2 -> 25
        else -> 50
    }

    const val GYM_SECONDS = 15 * 60
    const val RUN_METERS = 1_000
    fun gym(seconds: Int) = if (seconds < GYM_SECONDS) null else 30
    /** 10, más 5 por kilómetro entero, hasta 60. */
    fun run(meters: Int) = if (meters < RUN_METERS) null else (10 + 5 * (meters / 1000)).coerceAtMost(60)

    /** Cada [ZONE] cuadritos de mapa nuevos en el día, que es alrededor de un kilómetro por calles desconocidas: 5, hasta 30. */
    const val ZONE = 100
    fun explore(cells: Int) = (cells / ZONE * 5).coerceAtMost(30)
    /** Qué parte del barrio hay que conocer, en porcentaje, y cuánto paga. Una sola vez cada una. */
    val MARKS = listOf(10 to 25, 25 to 50, 50 to 100, 75 to 150)

    /** Una estadística abandonada baja: [FALL] de su mejor marca por semana después de [REST_WEEKS] completas, hasta la mitad. */
    const val REST_WEEKS = 2
    const val FALL = 0.02f
    const val FLOOR = 0.5f
}

/** Las estrellas avisan que se acumuló lo atrasado. No quitan nada: bajan al cumplir la misión o pasarla a otro día. */
object Stars {
    const val MAX = 5
    private const val MAX_DAYS = 3
    private const val POINTS = 3

    /** Cada misión vencida suma sus corazones por día de atraso, hasta [MAX_DAYS]; cada [POINTS] puntos, para arriba, son una estrella. */
    fun of(open: List<Mission>, rests: List<Rest>, today: LocalDate = LocalDate.now()): Int {
        if (rests.any { it.end == null }) return 0
        val points = open.sumOf { m -> if (m.due == null) 0 else m.priority * (ChronoUnit.DAYS.between(m.due, today) - Rest.days(rests, m.due, today)).coerceIn(0, MAX_DAYS.toLong()).toInt() }
        return ((points + POINTS - 1) / POINTS).coerceAtMost(MAX)
    }

    /** La marca final pide el dibujo de texto: sin ella podrían salir como emoji. */
    fun text(count: Int) = "★\uFE0E".repeat(count)
}

/** Un tiempo en el Refugio, con los dos días incluidos; sin [end] sigue abierto. Esos días no cuentan para las estrellas ni para las estadísticas. */
data class Rest(val start: LocalDate, val end: LocalDate?) {
    fun toJson(): JSONObject = JSONObject().put("de", start.toString()).putOpt("a", end?.toString())

    companion object {
        fun fromJson(o: JSONObject) = Rest(LocalDate.parse(o.getString("de")), if (o.has("a")) LocalDate.parse(o.getString("a")) else null)

        /** Cuántos días de Refugio hubo después de [from] y hasta [until]. Los períodos no se pisan. */
        fun days(rests: List<Rest>, from: LocalDate, until: LocalDate): Long = rests.sumOf { r ->
            (ChronoUnit.DAYS.between(maxOf(r.start, from.plusDays(1)), minOf(r.end ?: until, until)) + 1).coerceAtLeast(0)
        }
    }
}

/** Algo que se ganó: [respect] suma al rango y, como puntos, a la estadística [stat]. [id] dice de qué salió, para poder devolverlo. */
data class Gain(val id: String, val at: Long, val name: String, val respect: Int, val stat: Stat) {
    val day: LocalDate get() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("at", at).put("n", name).put("r", respect).put("st", stat.name)

    companion object {
        fun fromJson(o: JSONObject) = Gain(o.getString("id"), o.getLong("at"), o.optString("n"), o.getInt("r").coerceAtLeast(0), Stat.of(o.optString("st")))
    }
}

/** Cómo está una estadística. [points]: lo ganado menos lo que bajó. El nivel, de 1 a 10, sale de ahí. */
class Level(private val points: Float, private val top: Float, val last: LocalDate?, private val rested: Long) {
    val shown get() = points.roundToInt()
    val best get() = top.roundToInt()
    val number get() = STEPS.count { points >= it }
    /** Cuánto falta para el nivel que sigue; null en el último. */
    val missing get() = STEPS.getOrNull(number)?.let { ceil(it - points).toInt() }
    /** Lo avanzado dentro del nivel, de 0 a 1. */
    val part get() = STEPS.getOrNull(number)?.let { next -> STEPS[number - 1].let { from -> (points - from) / (next - from) } } ?: 1f
    /** Cuánto pierde por semana y hasta dónde. */
    val loss get() = (top * Pay.FALL).roundToInt().coerceAtLeast(1)
    val floor get() = (top * Pay.FLOOR).roundToInt()
    /** Desde cuándo pierde puntos si no se hace nada. */
    val fallsFrom: LocalDate? get() = last?.plusWeeks(Pay.REST_WEEKS + 1L)?.plusDays(rested)
    /** Lo que queda de la ventana de rutina, de 1 (recién hecho) a 0 (empieza a bajar). */
    fun window(today: LocalDate): Float = fallsFrom?.let { (ChronoUnit.DAYS.between(today, it) / ((Pay.REST_WEEKS + 1) * 7f)).coerceIn(0f, 1f) } ?: 0f

    companion object {
        /** Los puntos con los que empieza cada nivel. Yendo tres veces por semana al gimnasio, el 10 lleva alrededor de un año. */
        val STEPS = listOf(0, 100, 250, 500, 850, 1300, 1900, 2700, 3700, 5000)
    }
}

/** La ficha: la fecha de nacimiento y el registro de lo ganado. Todo lo demás se calcula de ahí. Queda en el teléfono. */
class Player(context: Context) {
    private val app = context.applicationContext
    private val sp = app.getSharedPreferences("ficha", Context.MODE_PRIVATE)

    var birth: LocalDate?
        get() = try { sp.getString(BIRTH, null)?.let(LocalDate::parse) } catch (_: java.time.DateTimeException) { null }
        set(v) = sp.edit().putString(BIRTH, v?.toString()).apply()

    var profile: Profile
        get() = try { sp.getString(PROFILE, null)?.let { Profile.fromJson(JSONObject(it)) } } catch (_: JSONException) { null } ?: Profile()
        set(v) = sp.edit().putString(PROFILE, v.toJson().toString()).apply()

    /** Para calcular las calorías. */
    val kg get() = profile.kg.takeIf { it > 0 } ?: Kcal.USUAL

    fun rests(): List<Rest> = try {
        JSONArray(sp.getString(RESTS, null) ?: "[]").let { a -> (0 until a.length()).map { Rest.fromJson(a.getJSONObject(it)) } }
    } catch (_: JSONException) { emptyList() } catch (_: java.time.DateTimeException) { emptyList() }

    /** Entrar al Refugio o salir. El día que se entra y el que se sale también descansan. */
    var resting: Boolean
        get() = rests().any { it.end == null }
        set(on) {
            val today = LocalDate.now()
            val all = rests()
            val last = all.lastOrNull()
            if (on == (last != null && last.end == null)) return
            val new = when {
                !on -> all.dropLast(1) + last!!.copy(end = today)
                // Si se salió hoy mismo, sigue el mismo período: así ningún día cuenta dos veces.
                last?.end == today -> all.dropLast(1) + last.copy(end = null)
                else -> all + Rest(today, null)
            }
            sp.edit().putString(RESTS, JSONArray(new.map { it.toJson() }).toString()).apply()
        }

    fun title(stat: Stat): String = sp.getString(NAME + stat.name, null) ?: stat.title
    fun rename(stat: Stat, name: String) = sp.edit().putString(NAME + stat.name, name.takeIf { it.isNotEmpty() && it != stat.title }).apply()

    /** Del más viejo al más nuevo. */
    fun gains(): List<Gain> = try {
        JSONArray(sp.getString(GAINS, null) ?: "[]").let { a -> (0 until a.length()).map { Gain.fromJson(a.getJSONObject(it)) } }.sortedBy { it.at }
    } catch (_: JSONException) { emptyList() }

    private fun save(gains: List<Gain>) = sp.edit().putString(GAINS, JSONArray(gains.map { it.toJson() }).toString()).apply()

    fun respect() = gains().sumOf { it.respect }

    // --- Ganar y devolver ---

    private fun gain(mission: Mission) = Pay.mission(mission.priority).let { Gain("m${mission.id}", System.currentTimeMillis(), mission.title, it, mission.stat) }
    private fun gain(run: Run) = Pay.run(run.meters)?.let { Gain("s${run.id}", run.id, "${run.kind.title} ${Fmt.km(run.meters.toDouble())} km", it, Stat.RESISTENCIA) }
    private fun gain(gym: GymSession) = Pay.gym(gym.seconds)?.let { Gain("g${gym.id}", gym.id, gym.name, it, Stat.FUERZA) }

    fun add(new: List<Gain>) {
        if (new.isEmpty()) return
        val all = gains()
        val known = all.mapTo(HashSet()) { it.id }
        val fresh = new.filter { it.id !in known }
        if (fresh.isNotEmpty()) save(all + fresh)
    }

    /** Anota el premio, o lo cambia si ya había uno con ese id. */
    fun replace(gain: Gain) = save(gains().filter { it.id != gain.id } + gain)

    fun earn(mission: Mission) = gain(mission).also { add(listOf(it)) }
    fun undoMission(id: Long) = undo("m$id")
    fun undoRun(id: Long) = undo("s$id")
    fun undoGym(id: Long) = undo("g$id")
    /** Deja, de los premios que empiezan con [prefix], solo los de [wanted]. Devuelve los nuevos. */
    fun settle(prefix: String, wanted: List<Gain>): List<Gain> {
        val all = gains()
        val ids = wanted.mapTo(HashSet()) { it.id }
        val kept = all.filter { !it.id.startsWith(prefix) || it.id in ids }
        val known = kept.mapTo(HashSet()) { it.id }
        val fresh = wanted.filter { it.id !in known }
        if (fresh.isNotEmpty() || kept.size != all.size) save(kept + fresh)
        return fresh
    }

    fun undo(id: String) = gains().let { all -> if (all.any { it.id == id }) save(all.filter { it.id != id }) }

    fun ofRun(id: Long) = gains().firstOrNull { it.id == "s$id" }
    fun ofGym(id: Long) = gains().firstOrNull { it.id == "g$id" }

    /** Anota lo entrenado que todavía no se contó, también lo de antes de que existiera la ficha. */
    fun count(workouts: Workouts) = add(workouts.runs().mapNotNull(::gain) + workouts.sessions().mapNotNull(::gain))

    // --- Estadísticas ---

    /** Cómo estaban las estadísticas al terminar [day]. */
    fun levels(day: LocalDate = LocalDate.now(), gains: List<Gain> = gains()): Map<Stat, Level> {
        val rests = rests()
        return Stat.entries.associateWith { stat -> level(stat, day, gains, rests) }
    }

    private fun level(stat: Stat, day: LocalDate, gains: List<Gain>, rests: List<Rest>): Level {
        var value = 0f
        var best = 0f
        var last: LocalDate? = null
        fun rest(until: LocalDate) {
            val from = last ?: return
            val lost = ((ChronoUnit.DAYS.between(from, until) - Rest.days(rests, from, until)) / 7 - Pay.REST_WEEKS).coerceAtLeast(0)
            value = (value - lost * best * Pay.FALL).coerceAtLeast(minOf(value, best * Pay.FLOOR))
        }
        for (g in gains) {
            val on = g.day
            if (g.stat != stat || on > day) continue
            rest(on)
            value += g.respect
            best = maxOf(best, value)
            last = on
        }
        rest(day)
        return Level(value, best, last, last?.let { Rest.days(rests, it, day) } ?: 0)
    }

    // --- Copia de seguridad ---

    fun export(): JSONObject = JSONObject().putOpt("nacimiento", birth?.toString()).put("perfil", profile.toJson()).putOpt("foto", Photo.export(app)).put("ganado", JSONArray(gains().map { it.toJson() })).put("refugio", JSONArray(rests().map { it.toJson() }))
        .put("nombres", JSONObject().apply { Stat.entries.forEach { stat -> sp.getString(NAME + stat.name, null)?.let { put(stat.name, it) } } })
        .putOpt(Body.KEY, sp.getString(Body.KEY, null)).also { Campaign.export(app, it) }

    /** Reemplaza todo por lo de [data], que ya pasó por [check]. */
    fun restore(data: JSONObject) {
        val edit = sp.edit().clear().putString(GAINS, data.getJSONArray("ganado").toString())
        if (data.has("nacimiento")) edit.putString(BIRTH, data.getString("nacimiento"))
        data.optJSONArray("refugio")?.let { edit.putString(RESTS, it.toString()) }
        data.optJSONObject("nombres")?.let { names -> Stat.entries.forEach { if (names.has(it.name)) edit.putString(NAME + it.name, names.getString(it.name)) } }
        data.optJSONObject("perfil")?.let { edit.putString(PROFILE, it.toString()) }
        for (key in listOf(Campaign.WEEK, Campaign.STORIES, Body.KEY)) if (data.has(key)) edit.putString(key, data.getString(key))
        edit.apply()
        Photo.restore(app, if (data.has("foto")) data.getString("foto") else null)
    }

    companion object {
        private const val BIRTH = "nacimiento"
        private const val GAINS = "ganado"
        private const val NAME = "nombre_"
        private const val RESTS = "refugio"
        private const val PROFILE = "perfil"

        /** Falla si algo no se puede leer, antes de tocar nada. */
        fun check(data: JSONObject) {
            if (data.has("nacimiento")) LocalDate.parse(data.getString("nacimiento"))
            data.optJSONArray("refugio")?.let { a -> for (i in 0 until a.length()) Rest.fromJson(a.getJSONObject(i)) }
            data.optJSONObject("perfil")?.let(Profile::fromJson)
            Campaign.check(data)
            if (data.has(Body.KEY)) Body.check(data.getString(Body.KEY))
            if (data.has("foto")) Photo.check(data.getString("foto"))
            data.getJSONArray("ganado").let { a -> for (i in 0 until a.length()) Gain.fromJson(a.getJSONObject(i)) }
        }

        /** "+25 de respeto", y el rango si se llegó a uno nuevo con esto. */
        fun news(context: Context, gain: Gain): String {
            val now = Player(context).respect()
            val rank = Rank.of(now)
            Sfx.earned(context, gain)
            return "+${gain.respect} de respeto y ${Player(context).title(gain.stat).lowercase()}" + if (rank != Rank.of(now - gain.respect)) ". Nuevo rango: ${rank.title}" else ""
        }

        /** "24/10/1990" en cualquiera de sus formas; null si no es una fecha posible. */
        fun parseBirth(text: String): LocalDate? = try {
            val (d, m, y) = text.trim().split('/', '-', '.', ' ').filter { it.isNotEmpty() }.also { require(it.size == 3) }.map { it.toInt() }
            LocalDate.of(y, m, d).takeIf { it < LocalDate.now() && it > LocalDate.now().minusYears(120) }
        } catch (_: RuntimeException) { null }
    }
}
