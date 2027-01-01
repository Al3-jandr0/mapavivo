package com.pronectis.mapavivo

import kotlin.math.roundToInt

/**
 * Calorías aproximadas: el esfuerzo (MET) por el peso y las horas. Los MET son los del Compendio de Actividades Físicas
 * de 2024 (pacompendium.com). Con el mismo esfuerzo cada cuerpo gasta distinto: siempre es una estimación.
 */
object Kcal {
    /** El peso que se usa mientras no se cargue uno. */
    const val USUAL = 70f
    private const val SERIES = 40

    /** Velocidad en km/h y esfuerzo. Entre dos puntos se reparte. */
    private val speeds = mapOf(
        RunKind.CORRER to listOf(5f to 3.3f, 6.6f to 6.5f, 7.3f to 7.8f, 8.2f to 8.5f, 9.1f to 9f, 9.9f to 9.3f, 10.8f to 10.5f, 11.3f to 11f, 12.1f to 11.8f, 13.8f to 12.5f, 14.5f to 13f, 16.1f to 14.8f, 17.7f to 16.8f, 19.3f to 18.5f),
        RunKind.CAMINAR to listOf(2f to 2.3f, 3.5f to 2.8f, 4f to 3f, 5f to 3.8f, 6f to 4.8f, 6.8f to 5.5f, 7.6f to 7f, 8.4f to 8.5f),
        RunKind.BICI to listOf(8.9f to 3.5f, 15.1f to 5.8f, 17.6f to 6.8f, 20.8f to 8f, 24.1f to 10f, 28.2f to 12f, 32.2f to 16.8f),
    )

    private fun met(kind: RunKind, kmh: Float): Float {
        val table = speeds.getValue(kind)
        val at = table.indexOfFirst { it.first >= kmh }
        if (at == 0) return table.first().second
        if (at < 0) return table.last().second
        val (a, low) = table[at - 1]
        val (b, high) = table[at]
        return low + (high - low) * (kmh - a) / (b - a)
    }

    private fun of(met: Float, kg: Float, seconds: Int) = (met * kg * seconds / 3600).roundToInt()

    fun run(kind: RunKind, meters: Double, seconds: Int, kg: Float) = if (seconds < 1 || meters < 1) 0 else of(met(kind, (meters / seconds * 3.6).toFloat()), kg, seconds)
    fun run(run: Run, kg: Float) = run(run.kind, run.meters.toDouble(), run.seconds, kg)

    private fun met(move: Move?): Float = when {
        move == null -> 3.5f
        move.gear == Gear.CASA -> if (move.muscle == Muscle.ABDOMEN) 2.8f else 3.8f
        move.compound && move.muscle.part == "Piernas" -> 5f
        else -> 3.5f
    }

    /** Las series con sus descansos. */
    fun exercise(e: Exercise, kg: Float) = of(met(e.move), kg, e.sets * (SERIES + e.rest))
    fun routine(routine: Routine, kg: Float) = routine.exercises.sumOf { exercise(it, kg) }

    /** Por el tiempo que duró. Si quedó abierta de más, cuenta hasta cinco minutos por serie. */
    fun gym(session: GymSession, kg: Float): Int {
        val sets = session.logs.sumOf { it.sets.size }
        val met = if (sets == 0) met(null) else session.logs.sumOf { (met(Moves.of(it.name)) * it.sets.size).toDouble() }.toFloat() / sets
        return of(met, kg, minOf(session.seconds, maxOf(1, session.sets) * 300))
    }
}
