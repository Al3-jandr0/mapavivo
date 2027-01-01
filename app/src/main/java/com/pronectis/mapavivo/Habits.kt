package com.pronectis.mapavivo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate

/** Cada cuánto vuelve una rutina: ciertos días de la semana, o un día del mes ([month], de 1 a 31). */
data class Repeat(val days: Set<DayOfWeek> = emptySet(), val month: Int = 0) {
    fun falls(day: LocalDate) = if (month > 0) day.dayOfMonth == minOf(month, day.lengthOfMonth()) else day.dayOfWeek in days

    val label: String get() = when {
        month > 0 -> "El $month de cada mes"
        days.size == 7 -> "Todos los días"
        days == WORK -> "Lun a vie"
        else -> days.sorted().joinToString(" ") { NAMES[it.ordinal] }
    }

    companion object {
        val NAMES = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
        val DAILY = Repeat(DayOfWeek.entries.toSet())
        val WORK = DayOfWeek.entries.take(5).toSet()
        fun on(vararg days: DayOfWeek) = Repeat(days.toSet())
    }
}

/**
 * Una rutina de misiones: una misión que se repite. ([Routine] es la de gimnasio, en Entrenar.)
 * Cada vez queda pendiente hasta que se cumple, se saltea o llega la siguiente: lo diario nunca
 * se acumula, y lo semanal o mensual que no se hizo figura como atrasado. [start] es el primer día que cuenta.
 */
data class Habit(
    val id: Long, val title: String, val repeat: Repeat, val start: LocalDate, val priority: Int = 1, val stat: Stat = Stat.DEFAULT,
    val placeId: Long? = null, val lat: Double? = null, val lon: Double? = null,
    val done: Set<LocalDate> = emptySet(), val skipped: Set<LocalDate> = emptySet(),
) {
    fun on(day: LocalDate) = day in done || (day >= start && repeat.falls(day))

    /** La última vez que tocó, hasta [today]. */
    private fun last(today: LocalDate): LocalDate? = generateSequence(today) { it.minusDays(1) }.takeWhile { it >= start }.take(32).firstOrNull { repeat.falls(it) }

    fun pending(today: LocalDate = LocalDate.now()): Mission? = last(today)?.takeIf { it !in done && it !in skipped }?.let(::mission)

    /** La vez del día [day], como misión. El número negativo no choca con el de ninguna misión guardada. */
    fun mission(day: LocalDate) = Mission(-(id * 100_000 + day.toEpochDay()), title, priority, day, placeId, lat, lon, day in done, stat, id)

    /** Cuántas veces seguidas se cumplió hasta ahora. Las salteadas no cortan la racha. */
    fun streak(today: LocalDate = LocalDate.now()): Int {
        var count = 0
        var day = today
        for (i in 0 until MAX_DONE) {
            if (day in done) count++ else if (day >= start && repeat.falls(day) && day !in skipped && day != today) return count
            if (day < start && done.none { it < day }) return count
            day = day.minusDays(1)
        }
        return count
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", title).put("p", priority).put("st", stat.name).put("de", start.toString())
        .put("dias", JSONArray(repeat.days.sorted().map { it.value })).put("mes", repeat.month)
        .putOpt("place", placeId).putOpt("la", lat).putOpt("lo", lon).put("h", dates(done)).put("s", dates(skipped))

    private fun dates(set: Set<LocalDate>) = JSONArray(set.sorted().takeLast(MAX_DONE).map { it.toString() })

    companion object {
        /** Cuántas veces cumplidas se recuerdan: más de un año de algo diario. Lo ganado queda aparte, en la ficha. */
        private const val MAX_DONE = 400

        private fun dates(o: JSONObject, key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { LocalDate.parse(a.getString(it)) }.toSet() }.orEmpty()

        fun fromJson(o: JSONObject) = Habit(
            id = o.getLong("id"), title = o.getString("t"),
            repeat = Repeat(o.getJSONArray("dias").let { a -> (0 until a.length()).map { DayOfWeek.of(a.getInt(it)) }.toSet() }, o.optInt("mes").coerceIn(0, 31)),
            start = LocalDate.parse(o.getString("de")), priority = o.optInt("p", 1).coerceIn(1, 3), stat = Stat.of(o.optString("st")),
            placeId = if (o.has("place")) o.getLong("place") else null,
            lat = if (o.has("la")) o.getDouble("la") else null, lon = if (o.has("lo")) o.getDouble("lo") else null,
            done = dates(o, "h"), skipped = dates(o, "s"),
        )
    }
}

object HabitStore : JsonStore<Habit>(Prefs.KEY_HABITS, Prefs.KEY_MISSIONS_REV) {
    override fun read(o: JSONObject) = Routine.fromJson(o)
    override fun write(item: Routine) = item.toJson()
    override fun id(item: Routine) = item.id

    fun byId(context: Context, id: Long) = all(context).firstOrNull { it.id == id }
    fun open(context: Context) = all(context).mapNotNull { it.pending() }

    fun mark(context: Context, mission: Mission, done: Boolean) {
        val routine = byId(context, mission.routine ?: return) ?: return
        val day = mission.due ?: return
        put(context, if (done) routine.copy(done = routine.done + day, skipped = routine.skipped - day) else routine.copy(done = routine.done - day))
    }

    fun skip(context: Context, mission: Mission) {
        val routine = byId(context, mission.routine ?: return) ?: return
        put(context, routine.copy(skipped = routine.skipped + (mission.due ?: return)))
    }
}

/** Una tarea sugerida, para no empezar de cero. */
class Template(val title: String, val glyph: Int, val stat: Stat, val priority: Int = 1, val repeat: Repeat? = null) {
    companion object {
        private fun t(title: String, glyph: Int, stat: Stat, priority: Int = 1, repeat: Repeat? = null) = Template(title, glyph, stat, priority, repeat)

        val all = listOf(
            t("Ir al gimnasio", R.drawable.l_dumbbell, Stat.FUERZA, 2, Repeat.on(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)),
            t("Hacer flexiones", R.drawable.l_dumbbell, Stat.FUERZA, 1, Repeat.DAILY),
            t("Estirar 10 minutos", R.drawable.l_user, Stat.FUERZA, 1, Repeat.DAILY),
            t("Cocinar sano", R.drawable.l_utensils, Stat.FUERZA),
            t("Salir a correr", R.drawable.l_run, Stat.RESISTENCIA, 2, Repeat.on(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY)),
            t("Caminar 30 minutos", R.drawable.l_walk, Stat.RESISTENCIA, 1, Repeat.DAILY),
            t("Andar en bici", R.drawable.l_bike, Stat.RESISTENCIA, 2, Repeat.on(DayOfWeek.SATURDAY)),
            t("Dormir 8 horas", R.drawable.l_home, Stat.RESISTENCIA, 1, Repeat.DAILY),
            t("Estudiar 1 hora", R.drawable.l_graduation_cap, Stat.CONCENTRACION, 2, Repeat(Repeat.WORK)),
            t("Leer 20 minutos", R.drawable.l_book_open, Stat.CONCENTRACION, 1, Repeat.DAILY),
            t("Practicar un idioma", R.drawable.l_languages, Stat.CONCENTRACION, 1, Repeat.DAILY),
            t("Planear la semana", R.drawable.l_cal, Stat.CONCENTRACION, 1, Repeat.on(DayOfWeek.SUNDAY)),
            t("Preparar un examen", R.drawable.l_note, Stat.CONCENTRACION, 3),
            t("Terminar una entrega", R.drawable.l_briefcase, Stat.CONCENTRACION, 3),
            t("Llamar a la familia", R.drawable.l_phone, Stat.CARISMA, 1, Repeat.on(DayOfWeek.SUNDAY)),
            t("Juntada con amigos", R.drawable.l_users, Stat.CARISMA, 2),
            t("Escribirle a alguien", R.drawable.l_chat, Stat.CARISMA),
            t("Salir a comer", R.drawable.l_utensils, Stat.CARISMA, 2),
            t("Comprar un regalo", R.drawable.l_heart, Stat.CARISMA),
            t("Compras del súper", R.drawable.l_cart, Stat.CALLE, 1, Repeat.on(DayOfWeek.SATURDAY)),
            t("Limpiar la casa", R.drawable.l_home, Stat.CALLE, 2, Repeat.on(DayOfWeek.SATURDAY)),
            t("Lavar la ropa", R.drawable.l_repeat, Stat.CALLE, 1, Repeat.on(DayOfWeek.SUNDAY)),
            t("Sacar la basura", R.drawable.l_trash, Stat.CALLE, 1, Repeat.DAILY),
            t("Pagar las cuentas", R.drawable.l_wallet, Stat.CALLE, 3, Repeat(month = 10)),
            t("Hacer un trámite", R.drawable.l_note, Stat.CALLE, 2),
            t("Sacar turno médico", R.drawable.l_heart_pulse, Stat.CALLE, 2),
            t("Pasear al perro", R.drawable.l_paw_print, Stat.CALLE, 1, Repeat.DAILY),
            t("Lavar el auto", R.drawable.l_car, Stat.CALLE),
        )
    }
}
