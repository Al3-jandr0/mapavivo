package com.pronectis.mapavivo

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Formas de salir. [maxSpeed], en metros por segundo: más rápido que eso es un error del GPS. [most] y [step]: hasta dónde y de a cuánto va la meta, en metros. [usual]: velocidad para calcular si todavía no hay salidas. */
enum class RunKind(val title: String, val doing: String, val maxSpeed: Float, val glyph: Int, val most: Int, val step: Int, val usual: Float) {
    CORRER("Correr", "CORRIENDO", 11f, R.drawable.l_run, 21_000, 500, 2.5f),
    CAMINAR("Caminar", "CAMINANDO", 5f, R.drawable.l_walk, 15_000, 500, 1.39f),
    BICI("Bici", "EN BICI", 25f, R.drawable.l_bike, 60_000, 1_000, 4.5f),
}

/** Una salida terminada. El recorrido va aparte, en [track], porque ocupa mucho más. [splits]: segundos de cada kilómetro entero. */
data class Run(val id: Long, val kind: RunKind, val seconds: Int, val meters: Int, val goal: Int, val splits: List<Int>) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("k", kind.name).put("s", seconds).put("m", meters).put("g", goal).put("km", JSONArray(splits))

    companion object {
        fun fromJson(o: JSONObject) = Run(o.getLong("id"), RunKind.entries.firstOrNull { it.name == o.optString("k") } ?: RunKind.CORRER,
            o.getInt("s"), o.getInt("m"), o.optInt("g"), o.optJSONArray("km")?.let { a -> (0 until a.length()).map { a.getInt(it) } }.orEmpty())
    }
}

/** Un ejercicio de una rutina. De [reps] a [top] repeticiones (o segundos); sin [top] es un número fijo. [muscle] va en los que no están en [Moves]. */
data class Exercise(val name: String, val sets: Int = 3, val reps: Int = 10, val kg: Float = 0f, val rest: Int = 90, val top: Int = 0, val muscle: Muscle? = null) {
    val move get() = Moves.of(name)
    val works get() = move?.muscle ?: muscle
    val timed get() = move?.timed ?: name.contains("(segundos)")
    /** La meta de cada serie. */
    val most get() = maxOf(top, reps)
    val range get() = (if (top > reps) "$reps a $top" else "$reps") + if (timed) " s" else ""

    fun toJson(): JSONObject = JSONObject().put("n", name).put("s", sets).put("r", reps).put("kg", kg.toDouble()).put("d", rest).put("t", top).putOpt("m", muscle?.name)
    /** "3 × 8 a 12 · 40 kg · 1:30 de descanso" */
    fun summary() = listOfNotNull("$sets × $range", if (kg > 0) "${Fmt.kg(kg)} kg" else null, "${Fmt.time(rest)} de descanso").joinToString(" · ")

    companion object {
        fun fromJson(o: JSONObject) = Exercise(o.getString("n"), o.optInt("s", 3).coerceIn(1, 20), o.optInt("r", 10).coerceIn(1, MAX_REPS),
            o.optDouble("kg", 0.0).toFloat().coerceIn(0f, 999f), o.optInt("d", 90).coerceIn(0, 600), o.optInt("t").coerceIn(0, MAX_REPS), Muscle.of(o.optString("m")))
        const val MAX_REPS = 300
    }
}

data class Routine(val id: Long, val name: String, val exercises: List<Exercise>) {
    val muscles get() = exercises.mapNotNull { it.works }.distinct()
    /** Minutos aproximados: cada serie son unos 40 segundos más el descanso. */
    val minutes get() = exercises.sumOf { it.sets * (40 + it.rest) } / 60

    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("e", JSONArray(exercises.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject) = Routine(o.getLong("id"), o.getString("n"),
            o.getJSONArray("e").let { a -> (0 until a.length()).map { Exercise.fromJson(a.getJSONObject(it)) } })
    }
}

/** Una serie hecha. */
data class SetDone(val reps: Int, val kg: Float) {
    /** Para comparar series de distinto peso: lo que se podría levantar una sola vez, según la fórmula de Epley. Sin peso cuentan las repeticiones. */
    val power get() = if (kg > 0) 1000 + kg * (1 + minOf(reps, 15) / 30f) else reps.toFloat()
    fun label(timed: Boolean) = if (kg > 0) "${Fmt.kg(kg)} × $reps" + (if (timed) " s" else "") else if (timed) "$reps s" else "$reps"
}

/** Lo que se hizo de un ejercicio en un entrenamiento. */
data class ExerciseLog(val name: String, val muscle: Muscle?, val sets: List<SetDone>) {
    val timed get() = Moves.of(name)?.timed ?: name.contains("(segundos)")
    fun label() = (if (sets.any { it.kg > 0 }) "kg × ${if (timed) "s" else "rep"}:  " else "") + sets.joinToString("   ") { it.label(timed) }

    fun toJson(): JSONObject = JSONObject().put("n", name).putOpt("m", muscle?.name)
        .put("s", JSONArray(sets.map { JSONArray().put(it.reps).put(it.kg.toDouble()) }))

    companion object {
        fun fromJson(o: JSONObject) = ExerciseLog(o.getString("n"), Muscle.of(o.optString("m")), o.getJSONArray("s").let { a ->
            (0 until a.length()).map { i -> a.getJSONArray(i).let { SetDone(it.getInt(0).coerceIn(1, Exercise.MAX_REPS), it.getDouble(1).toFloat().coerceIn(0f, 999f)) } }
        })
    }
}

/** Una rutina hecha. [volume]: kilos por repeticiones, sumados. Las de antes de la 0.20 no traen [logs]. */
data class GymSession(val id: Long, val name: String, val seconds: Int, val sets: Int, val volume: Int, val logs: List<ExerciseLog> = emptyList(), val routine: Long? = null) {
    val day: LocalDate get() = Coach.day(id)
    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("s", seconds).put("h", sets).put("v", volume)
        .put("l", JSONArray(logs.map { it.toJson() })).putOpt("ru", routine)

    companion object {
        fun fromJson(o: JSONObject) = GymSession(o.getLong("id"), o.getString("n"), o.getInt("s"), o.getInt("h"), o.optInt("v"),
            o.optJSONArray("l")?.let { a -> (0 until a.length()).map { ExerciseLog.fromJson(a.getJSONObject(it)) } }.orEmpty(), if (o.has("ru")) o.getLong("ru") else null)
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

    fun coach() = Coach(sessions())

    fun removeSession(id: Long) {
        save(SESSIONS, sessions().filter { it.id != id }.map { it.toJson() })
        Player(context).undoGym(id)
    }

    /** A cuántos metros por segundo se suele salir, por las últimas salidas de más de un kilómetro. */
    fun speed(kind: RunKind): Float = runs().filter { it.kind == kind && it.meters >= 1000 && it.seconds > 0 }.take(5)
        .let { last -> if (last.isEmpty()) kind.usual else last.sumOf { it.meters }.toFloat() / last.sumOf { it.seconds } }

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
        fun monday(): LocalDate = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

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
