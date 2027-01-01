package com.pronectis.mapavivo

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Formas de salir. [maxSpeed], en metros por segundo: más rápido que eso es un error del GPS. */
enum class RunKind(val title: String, val doing: String, val maxSpeed: Float, val glyph: Int) {
    CORRER("Correr", "CORRIENDO", 11f, R.drawable.l_run),
    CAMINAR("Caminar", "CAMINANDO", 5f, R.drawable.l_walk),
    BICI("Bici", "EN BICI", 25f, R.drawable.l_bike),
}

/** Una salida terminada. El recorrido va aparte, en [track], porque ocupa mucho más. [splits]: segundos de cada kilómetro entero. */
data class Run(val id: Long, val kind: RunKind, val seconds: Int, val meters: Int, val goal: Int, val splits: List<Int>) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("k", kind.name).put("s", seconds).put("m", meters).put("g", goal).put("km", JSONArray(splits))

    companion object {
        fun fromJson(o: JSONObject) = Run(o.getLong("id"), RunKind.entries.firstOrNull { it.name == o.optString("k") } ?: RunKind.CORRER,
            o.getInt("s"), o.getInt("m"), o.optInt("g"), o.optJSONArray("km")?.let { a -> (0 until a.length()).map { a.getInt(it) } }.orEmpty())
    }
}

data class Exercise(val name: String, val sets: Int = 3, val reps: Int = 10, val kg: Float = 0f, val rest: Int = 90) {
    fun toJson(): JSONObject = JSONObject().put("n", name).put("s", sets).put("r", reps).put("kg", kg.toDouble()).put("d", rest)
    /** "3 × 10 · 40 kg · 1:30 de descanso" */
    fun summary() = listOfNotNull("$sets × $reps", if (kg > 0) "${Fmt.kg(kg)} kg" else null, "${Fmt.time(rest)} de descanso").joinToString(" · ")

    companion object {
        fun fromJson(o: JSONObject) = Exercise(o.getString("n"), o.optInt("s", 3).coerceIn(1, 20), o.optInt("r", 10).coerceIn(1, 100),
            o.optDouble("kg", 0.0).toFloat().coerceIn(0f, 999f), o.optInt("d", 90).coerceIn(0, 600))
    }
}

data class Routine(val id: Long, val name: String, val exercises: List<Exercise>) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("e", JSONArray(exercises.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject) = Routine(o.getLong("id"), o.getString("n"),
            o.getJSONArray("e").let { a -> (0 until a.length()).map { Exercise.fromJson(a.getJSONObject(it)) } })

        /** Para probar sin tener que armar una. Sin peso: cada uno pone el suyo. */
        fun sample() = Routine(System.currentTimeMillis(), "Cuerpo completo", listOf(
            Exercise("Sentadillas"), Exercise("Flexiones de brazos"), Exercise("Remo"), Exercise("Plancha (segundos)", 3, 30, 0f, 60)))
    }
}

/** Una rutina hecha. [volume]: kilos por repeticiones, sumados. */
data class GymSession(val id: Long, val name: String, val seconds: Int, val sets: Int, val volume: Int) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("s", seconds).put("h", sets).put("v", volume)

    companion object {
        fun fromJson(o: JSONObject) = GymSession(o.getLong("id"), o.getString("n"), o.getInt("s"), o.getInt("h"), o.optInt("v"))
    }
}

/** Lo que se entrenó y las rutinas. Va en su propio archivo de ajustes, para no cargarlo con el mapa. */
class Workouts(private val context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("entrenar", Context.MODE_PRIVATE)
    private val folder get() = File(context.filesDir, "salidas").apply { mkdirs() }

    private fun <T> list(key: String, read: (JSONObject) -> T): List<T> = try {
        JSONArray(sp.getString(key, null) ?: "[]").let { a -> (0 until a.length()).map { read(a.getJSONObject(it)) } }
    } catch (_: JSONException) { emptyList() }

    private fun save(key: String, items: List<JSONObject>) = sp.edit().putString(key, JSONArray(items).toString()).apply()

    fun runs() = list(RUNS, Run::fromJson).sortedByDescending { it.id }
    fun run(id: Long) = runs().firstOrNull { it.id == id }
    fun routines() = list(ROUTINES, Routine::fromJson)
    fun sessions() = list(SESSIONS, GymSession::fromJson).sortedByDescending { it.id }

    fun track(id: Long): String = try { File(folder, "$id.txt").readText() } catch (_: java.io.IOException) { "" }

    fun add(run: Run, track: String) {
        File(folder, "${run.id}.txt").writeText(track)
        save(RUNS, (runs().filter { it.id != run.id } + run).map { it.toJson() })
        Player(context).count(this)
    }

    fun removeRun(id: Long) {
        File(folder, "$id.txt").delete()
        save(RUNS, runs().filter { it.id != id }.map { it.toJson() })
        Player(context).undoRun(id)
    }

    fun put(routine: Routine) {
        val all = routines()
        save(ROUTINES, (if (all.any { it.id == routine.id }) all.map { if (it.id == routine.id) routine else it } else all + routine).map { it.toJson() })
    }

    fun removeRoutine(id: Long) = save(ROUTINES, routines().filter { it.id != id }.map { it.toJson() })
    fun add(session: GymSession) {
        save(SESSIONS, (sessions() + session).map { it.toJson() })
        Player(context).count(this)
    }

    fun removeSession(id: Long) {
        save(SESSIONS, sessions().filter { it.id != id }.map { it.toJson() })
        Player(context).undoGym(id)
    }

    /** Los días de esta semana, de lunes a domingo, en los que se entrenó. */
    fun week(): List<Boolean> {
        val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val days = (runs().map { it.id } + sessions().map { it.id }).map { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }.toSet()
        return (0L..6L).map { monday.plusDays(it) in days }
    }

    // --- Copia de seguridad ---

    fun export(): JSONObject = JSONObject()
        .put("salidas", JSONArray(runs().map { it.toJson().put("t", track(it.id)) }))
        .put("rutinas", JSONArray(routines().map { it.toJson() }))
        .put("gimnasio", JSONArray(sessions().map { it.toJson() }))

    /** Reemplaza todo por lo de [data], que ya pasó por [check]. */
    fun restore(data: JSONObject) {
        folder.listFiles()?.forEach { it.delete() }
        val runs = data.getJSONArray("salidas").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        runs.forEach { File(folder, "${it.getLong("id")}.txt").writeText(it.optString("t")) }
        sp.edit().putString(RUNS, JSONArray(runs.map { Run.fromJson(it).toJson() }).toString())
            .putString(ROUTINES, data.getJSONArray("rutinas").toString()).putString(SESSIONS, data.getJSONArray("gimnasio").toString()).apply()
    }

    companion object {
        private const val RUNS = "salidas"
        private const val ROUTINES = "rutinas"
        private const val SESSIONS = "gimnasio"
        const val GYM_NOW = "rutina_en_curso"

        /** Falla si algo no se puede leer, antes de tocar nada. */
        fun check(data: JSONObject) {
            fun each(key: String, read: (JSONObject) -> Unit) = data.getJSONArray(key).let { a -> for (i in 0 until a.length()) read(a.getJSONObject(i)) }
            each("salidas") { Run.fromJson(it); Track.decode(it.optString("t")) }
            each("rutinas") { Routine.fromJson(it) }
            each("gimnasio") { GymSession.fromJson(it) }
        }
    }
}

/** Recorridos como texto: los puntos con el formato de polilínea de Google y un espacio entre tramo y tramo (las pausas cortan la línea). */
object Track {
    fun encode(parts: List<List<Pair<Double, Double>>>): String = parts.filter { it.isNotEmpty() }.joinToString(" ") { points ->
        val out = StringBuilder()
        var lat = 0L
        var lon = 0L
        fun put(delta: Long) {
            var v = if (delta < 0) (delta shl 1).inv() else delta shl 1
            while (v >= 0x20) { out.append(((v and 0x1f or 0x20) + 63).toInt().toChar()); v = v shr 5 }
            out.append((v + 63).toInt().toChar())
        }
        for ((a, o) in points) {
            val la = Math.round(a * 1e5)
            val lo = Math.round(o * 1e5)
            put(la - lat); put(lo - lon)
            lat = la; lon = lo
        }
        out
    }

    fun decode(text: String): List<List<Pair<Double, Double>>> = text.split(' ').filter { it.isNotEmpty() }.map { part ->
        val points = ArrayList<Pair<Double, Double>>()
        var at = 0
        var lat = 0L
        var lon = 0L
        fun next(): Long {
            var v = 0L
            var shift = 0
            while (at < part.length) {
                val b = part[at++].code - 63
                v = v or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if (v and 1L != 0L) (v shr 1).inv() else v shr 1
        }
        while (at < part.length) { lat += next(); lon += next(); points += lat / 1e5 to lon / 1e5 }
        points
    }
}

/** Números como se escriben acá. */
object Fmt {
    private val AR = Locale("es", "AR")
    fun km(meters: Double): String = "%.2f".format(AR, meters / 1000)
    fun kg(value: Float): String = if (value % 1f == 0f) "${value.toInt()}" else "%.1f".format(AR, value)
    fun time(seconds: Int): String = if (seconds >= 3600) "%d:%02d:%02d".format(Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60)
        else "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
    /** Minutos por kilómetro; una raya mientras no hay distancia para calcularlo. */
    fun pace(seconds: Double, meters: Double): String = if (meters < 50 || seconds / meters > 3.6) "–:––" else time(Math.round(seconds / meters * 1000).toInt())
    fun goal(meters: Int): String = if (meters % 1000 == 0) "${meters / 1000} km" else "${km(meters.toDouble()).trimEnd('0')} km"
}
