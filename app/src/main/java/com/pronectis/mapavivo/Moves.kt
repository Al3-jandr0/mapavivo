package com.pronectis.mapavivo

import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Grupos musculares que se siguen por semana. [big] son los que conviene entrenar primero. */
enum class Muscle(val title: String, val big: Boolean = false) {
    PECHO("Pecho", true), ESPALDA("Espalda", true), HOMBROS("Hombros"), BICEPS("Bíceps"), TRICEPS("Tríceps"),
    CUADRICEPS("Cuádriceps", true), ISQUIOS("Isquios", true), GLUTEOS("Glúteos", true), GEMELOS("Gemelos"), ABDOMEN("Abdomen");

    /** La parte del cuerpo, como se dice en el gimnasio. */
    val part get() = when (this) {
        BICEPS, TRICEPS -> "Brazos"
        CUADRICEPS, ISQUIOS, GLUTEOS, GEMELOS -> "Piernas"
        else -> title
    }

    companion object {
        /** Series por semana que se recomiendan para ganar músculo (guía de ACSM de 2026: alrededor de 10 por grupo). */
        const val GOAL = 10
        fun of(name: String?) = entries.firstOrNull { it.name == name }
    }
}

/** Con qué se entrena. */
enum class Gear(val title: String) { GIMNASIO("Gimnasio"), MANCUERNAS("Mancuernas"), CASA("Sin equipo") }

/** Un ejercicio conocido. [compound]: mueve varias articulaciones, va primero. [timed]: se cuenta en segundos. */
class Move(val name: String, val muscle: Muscle, val gear: Gear, val also: List<Muscle>, val compound: Boolean, val timed: Boolean)

object Moves {
    private fun c(name: String, muscle: Muscle, gear: Gear, vararg also: Muscle) = Move(name, muscle, gear, also.toList(), compound = true, timed = false)
    private fun i(name: String, muscle: Muscle, gear: Gear, vararg also: Muscle) = Move(name, muscle, gear, also.toList(), compound = false, timed = false)
    private fun t(name: String, muscle: Muscle, gear: Gear, vararg also: Muscle) = Move(name, muscle, gear, also.toList(), compound = false, timed = true)

    val all: List<Move> = with(Muscle.PECHO) { listOf(
        c("Press de banca", this, Gear.GIMNASIO, Muscle.TRICEPS, Muscle.HOMBROS),
        c("Press de pecho en máquina", this, Gear.GIMNASIO, Muscle.TRICEPS, Muscle.HOMBROS),
        c("Fondos en paralelas", this, Gear.GIMNASIO, Muscle.TRICEPS, Muscle.HOMBROS),
        i("Cruce de poleas", this, Gear.GIMNASIO),
        c("Press inclinado con mancuernas", this, Gear.MANCUERNAS, Muscle.HOMBROS, Muscle.TRICEPS),
        c("Press en el piso con mancuernas", this, Gear.MANCUERNAS, Muscle.TRICEPS),
        i("Aperturas con mancuernas", this, Gear.MANCUERNAS),
        c("Flexiones de brazos", this, Gear.CASA, Muscle.TRICEPS, Muscle.HOMBROS),
        c("Flexiones con pies elevados", this, Gear.CASA, Muscle.HOMBROS, Muscle.TRICEPS),
        c("Flexiones con manos elevadas", this, Gear.CASA, Muscle.TRICEPS),
    ) } + with(Muscle.ESPALDA) { listOf(
        c("Jalón al pecho", this, Gear.GIMNASIO, Muscle.BICEPS),
        c("Remo con barra", this, Gear.GIMNASIO, Muscle.BICEPS),
        c("Remo sentado en polea", this, Gear.GIMNASIO, Muscle.BICEPS),
        c("Dominadas", this, Gear.GIMNASIO, Muscle.BICEPS),
        c("Remo con mancuerna", this, Gear.MANCUERNAS, Muscle.BICEPS),
        c("Remo inclinado con dos mancuernas", this, Gear.MANCUERNAS, Muscle.BICEPS),
        i("Pullover con mancuerna", this, Gear.MANCUERNAS, Muscle.PECHO),
        c("Remo con mochila", this, Gear.CASA, Muscle.BICEPS),
        i("Superman", this, Gear.CASA, Muscle.GLUTEOS),
    ) } + with(Muscle.HOMBROS) { listOf(
        c("Press militar", this, Gear.GIMNASIO, Muscle.TRICEPS),
        i("Face pull", this, Gear.GIMNASIO, Muscle.ESPALDA),
        i("Elevaciones laterales en polea", this, Gear.GIMNASIO),
        c("Press de hombros con mancuernas", this, Gear.MANCUERNAS, Muscle.TRICEPS),
        i("Elevaciones laterales", this, Gear.MANCUERNAS),
        i("Pájaros", this, Gear.MANCUERNAS, Muscle.ESPALDA),
        c("Flexiones en pica", this, Gear.CASA, Muscle.TRICEPS),
        i("Plancha tocando los hombros", this, Gear.CASA, Muscle.ABDOMEN),
    ) } + with(Muscle.BICEPS) { listOf(
        i("Curl con barra", this, Gear.GIMNASIO), i("Curl en polea", this, Gear.GIMNASIO),
        i("Curl con mancuernas", this, Gear.MANCUERNAS), i("Curl martillo", this, Gear.MANCUERNAS), i("Curl concentrado", this, Gear.MANCUERNAS),
        i("Curl con mochila", this, Gear.CASA),
    ) } + with(Muscle.TRICEPS) { listOf(
        i("Extensión de tríceps en polea", this, Gear.GIMNASIO), c("Press de banca cerrado", this, Gear.GIMNASIO, Muscle.PECHO),
        i("Extensión sobre la cabeza", this, Gear.MANCUERNAS), i("Patada de tríceps", this, Gear.MANCUERNAS),
        c("Flexiones cerradas", this, Gear.CASA, Muscle.PECHO), c("Fondos en silla", this, Gear.CASA, Muscle.PECHO),
    ) } + with(Muscle.CUADRICEPS) { listOf(
        c("Sentadilla con barra", this, Gear.GIMNASIO, Muscle.GLUTEOS), c("Prensa de piernas", this, Gear.GIMNASIO, Muscle.GLUTEOS), i("Extensión de piernas", this, Gear.GIMNASIO),
        c("Sentadilla con mancuerna al pecho", this, Gear.MANCUERNAS, Muscle.GLUTEOS), c("Zancadas con mancuernas", this, Gear.MANCUERNAS, Muscle.GLUTEOS),
        c("Sentadilla búlgara", this, Gear.MANCUERNAS, Muscle.GLUTEOS),
        c("Sentadillas", this, Gear.CASA, Muscle.GLUTEOS), c("Zancadas", this, Gear.CASA, Muscle.GLUTEOS), t("Sentadilla contra la pared", this, Gear.CASA),
    ) } + with(Muscle.ISQUIOS) { listOf(
        c("Peso muerto rumano", this, Gear.GIMNASIO, Muscle.GLUTEOS), i("Curl femoral en máquina", this, Gear.GIMNASIO), c("Peso muerto", this, Gear.GIMNASIO, Muscle.GLUTEOS, Muscle.ESPALDA),
        c("Peso muerto rumano con mancuernas", this, Gear.MANCUERNAS, Muscle.GLUTEOS), c("Peso muerto a una pierna", this, Gear.MANCUERNAS, Muscle.GLUTEOS),
        i("Curl femoral deslizando los pies", this, Gear.CASA, Muscle.GLUTEOS), c("Buenos días sin peso", this, Gear.CASA, Muscle.GLUTEOS),
    ) } + with(Muscle.GLUTEOS) { listOf(
        c("Hip thrust con barra", this, Gear.GIMNASIO, Muscle.ISQUIOS), i("Patada de glúteo en polea", this, Gear.GIMNASIO),
        c("Hip thrust con mancuerna", this, Gear.MANCUERNAS, Muscle.ISQUIOS), c("Subidas al banco", this, Gear.MANCUERNAS, Muscle.CUADRICEPS),
        c("Puente de glúteos", this, Gear.CASA, Muscle.ISQUIOS), i("Patada de glúteo", this, Gear.CASA),
    ) } + with(Muscle.GEMELOS) { listOf(
        i("Gemelos en máquina", this, Gear.GIMNASIO), i("Gemelos con mancuernas", this, Gear.MANCUERNAS), i("Elevación de talones", this, Gear.CASA),
    ) } + with(Muscle.ABDOMEN) { listOf(
        i("Abdominales en polea", this, Gear.GIMNASIO), i("Elevación de piernas colgado", this, Gear.GIMNASIO), i("Giro ruso", this, Gear.MANCUERNAS),
        t("Plancha", this, Gear.CASA), i("Bicho muerto", this, Gear.CASA), t("Plancha lateral", this, Gear.CASA), i("Abdominales cortos", this, Gear.CASA), t("Escaladores", this, Gear.CASA),
    ) }

    /** Sin mayúsculas ni tildes, para buscar y comparar nombres. */
    fun key(name: String): String = Normalizer.normalize(name.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    private val byKey = all.associateBy { key(it.name) }
    /** Nombres de la rutina de ejemplo de antes de la 0.20. */
    private val old = mapOf("plancha (segundos)" to "plancha", "remo" to "remo con mancuerna")

    /** El nombre de un ejercicio seguido de la parte del cuerpo, más chica y de color. */
    fun titled(name: String, muscle: Muscle?): CharSequence = if (muscle == null) name else SpannableString("$name  ${muscle.part.uppercase()}").apply {
        setSpan(RelativeSizeSpan(0.72f), name.length, length, 0)
        setSpan(ForegroundColorSpan(MiniUi.SOFT_PINK), name.length, length, 0)
    }

    fun of(name: String): Move? = key(name).let { byKey[old[it] ?: it] }

    /** Lo que se puede hacer con [gear] para [muscle], lo más indicado primero. Con equipo también valen los que no lo usan. */
    fun choices(muscle: Muscle, gear: Gear) = all.filter { it.muscle == muscle && it.gear >= gear }.sortedWith(compareBy({ it.gear }, { !it.compound }))
}

/** Qué se busca. El rango de repeticiones y el descanso salen de acá. */
enum class Goal(val title: String) {
    MUSCULO("Músculo"), FUERZA("Fuerza"), AGUANTE("Aguante");

    fun dose(move: Move): Exercise {
        val weight = move.gear != Gear.CASA
        val (from, to, rest) = when {
            move.timed -> Triple(30, 60, 60)
            this == MUSCULO -> if (weight) Triple(8, 12, 90) else Triple(8, 15, 75)
            this == FUERZA -> if (!weight) Triple(5, 10, 120) else if (move.compound) Triple(4, 6, 180) else Triple(8, 10, 120)
            else -> if (weight) Triple(15, 20, 45) else Triple(15, 25, 45)
        }
        return Exercise(move.name, 3, from, 0f, rest, to)
    }
}

/** Qué parte del cuerpo toca. */
enum class Focus(val title: String, val muscles: List<Muscle>) {
    FALTA("Lo que falta", emptyList()),
    COMPLETO("Cuerpo completo", listOf(Muscle.CUADRICEPS, Muscle.PECHO, Muscle.ESPALDA, Muscle.ISQUIOS, Muscle.HOMBROS, Muscle.ABDOMEN)),
    TORSO("Torso", listOf(Muscle.PECHO, Muscle.ESPALDA, Muscle.HOMBROS, Muscle.ESPALDA, Muscle.BICEPS, Muscle.TRICEPS)),
    PIERNAS("Piernas", listOf(Muscle.CUADRICEPS, Muscle.ISQUIOS, Muscle.GLUTEOS, Muscle.CUADRICEPS, Muscle.GEMELOS, Muscle.ABDOMEN)),
    EMPUJE("Empuje", listOf(Muscle.PECHO, Muscle.HOMBROS, Muscle.PECHO, Muscle.HOMBROS, Muscle.TRICEPS, Muscle.TRICEPS)),
    TIRON("Tirón", listOf(Muscle.ESPALDA, Muscle.ESPALDA, Muscle.BICEPS, Muscle.ESPALDA, Muscle.BICEPS)),
    BRAZOS("Brazos", listOf(Muscle.BICEPS, Muscle.TRICEPS, Muscle.BICEPS, Muscle.TRICEPS, Muscle.HOMBROS)),
    ABDOMEN("Abdomen", listOf(Muscle.ABDOMEN, Muscle.ABDOMEN, Muscle.ABDOMEN, Muscle.GLUTEOS)),
}

/** Una semana armada: cada entrenamiento se guarda como rutina. */
enum class Plan(val title: String, val detail: String, val days: List<Focus>) {
    DOS("2 días", "Cuerpo completo", listOf(Focus.COMPLETO, Focus.COMPLETO)),
    TRES("3 días", "Cuerpo completo", listOf(Focus.COMPLETO, Focus.COMPLETO, Focus.COMPLETO)),
    CUATRO("4 días", "Torso y piernas", listOf(Focus.TORSO, Focus.PIERNAS, Focus.TORSO, Focus.PIERNAS)),
    SEIS("6 días", "Empuje, tirón y piernas, dos vueltas", listOf(Focus.EMPUJE, Focus.TIRON, Focus.PIERNAS)),
}

/** Arma entrenamientos y dice con cuánto seguir, a partir de lo que se anotó. */
class Coach(private val sessions: List<GymSession>) {
    /** [sessions] va de lo más nuevo a lo más viejo. */
    class Tip(val kg: Float, val reps: Int, val text: String?)

    /** Todas las veces que se hizo un ejercicio, la última primero. */
    fun history(name: String): List<Pair<GymSession, ExerciseLog>> {
        val key = Moves.of(name)?.name ?: Moves.key(name)
        return sessions.mapNotNull { s -> s.logs.firstOrNull { (Moves.of(it.name)?.name ?: Moves.key(it.name)) == key && it.sets.isNotEmpty() }?.let { s to it } }
    }

    fun last(name: String) = history(name).firstOrNull()?.second
    fun best(name: String): SetDone? = history(name).flatMap { it.second.sets }.maxByOrNull { it.power }

    /** Con qué peso y repeticiones arrancar. Al llegar al tope del rango en todas las series sube el peso, como mucho un 10 %. */
    fun tip(e: Exercise): Tip {
        val last = last(e.name)?.sets ?: return Tip(e.kg, e.reps, if (e.kg > 0 || e.move?.gear == Gear.CASA) null else "Primera vez: elegí un peso con el que llegues justo")
        val kg = last.maxOf { it.kg }
        val worked = last.filter { it.kg == kg }
        val low = worked.minOf { it.reps }
        val top = e.most
        val full = last.size >= e.sets && worked.size == last.size && low >= top
        val unit = if (e.timed) "segundos" else "repeticiones"
        if (!full) return Tip(kg, (low + if (e.timed) 5 else 1).coerceIn(minOf(e.reps, top), top), if (low < top) "Buscá llegar a $top $unit en las ${e.sets} series" else null)
        if (kg <= 0f) return Tip(0f, top, if (e.timed) "Ya llegás a $top segundos: probá una variante más difícil" else "Ya llegás a $top: sumá peso o probá una variante más difícil")
        val more = kg + step(kg)
        return Tip(more, e.reps, "Subí a ${Fmt.kg(more)} kg: la última vez llegaste a $top en todas")
    }

    private fun step(kg: Float) = listOf(5f, 2.5f, 2f, 1f).firstOrNull { it <= kg * 0.1f } ?: 1f

    /** Series de esta semana por grupo. Un músculo que solo ayuda cuenta media serie. */
    fun week(monday: LocalDate): Map<Muscle, Float> = sets(sessions.filter { it.day >= monday })

    /** Lo que menos se trabajó va primero, y al final lo que se hizo hace menos de dos días. */
    private fun missing(monday: LocalDate): List<Muscle> {
        val week = week(monday)
        val fresh = sets(sessions.filter { ChronoUnit.HOURS.between(Instant.ofEpochMilli(it.id), Instant.now()) < 48 }).filterValues { it >= 2 }.keys
        return Muscle.entries.sortedWith(compareBy({ it in fresh }, { week[it] ?: 0f }, { !it.big }))
    }

    /** [variant] cambia los ejercicios sin cambiar qué se trabaja. */
    fun build(focus: Focus, goal: Goal, gear: Gear, variant: Int, monday: LocalDate, name: String = focus.title): Routine {
        val muscles = if (focus != Focus.FALTA) focus.muscles else missing(monday).let { m -> (m.take(5) + m.first()).sortedBy { !it.big } }
        val used = mutableListOf<Move>()
        for (muscle in muscles) {
            val choices = Moves.choices(muscle, gear)
            // Primero lo propio del equipo elegido; con eso agotado, lo demás.
            val own = choices.filter { it.gear == gear }.ifEmpty { choices }
            val turn = variant + used.count { it.muscle == muscle }
            val pick = own.indices.map { own[(it + turn) % own.size] }.firstOrNull { it !in used } ?: choices.firstOrNull { it !in used } ?: continue
            used += pick
        }
        return Routine(System.currentTimeMillis(), name, used.map { dose(goal, it) })
    }

    private fun dose(goal: Goal, move: Move) = goal.dose(move).let { e -> e.copy(kg = last(move.name)?.sets?.maxOf { it.kg } ?: 0f) }

    /** El siguiente ejercicio para el mismo músculo que no esté en [taken]. */
    fun swap(e: Exercise, gear: Gear, goal: Goal, taken: List<String>): Exercise? {
        val move = Moves.of(e.name) ?: return null
        val choices = Moves.choices(move.muscle, gear)
        val at = choices.indexOf(move)
        return choices.indices.map { choices[(at + 1 + it) % choices.size] }.firstOrNull { it != move && it.name !in taken }?.let { dose(goal, it) }
    }

    companion object {
        fun sets(sessions: List<GymSession>): Map<Muscle, Float> = HashMap<Muscle, Float>().apply {
            for (s in sessions) for (log in s.logs) {
                val move = Moves.of(log.name)
                (move?.muscle ?: log.muscle)?.let { merge(it, log.sets.size.toFloat(), Float::plus) }
                move?.also?.forEach { merge(it, log.sets.size / 2f, Float::plus) }
            }
        }

        fun day(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    }
}
