package com.pronectis.mapavivo

import android.app.Activity
import android.text.TextUtils
import android.widget.ImageView
import android.widget.LinearLayout
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** La solapa Progreso de Entrenar: semana contra semana, récords y cada ejercicio. */
class ProgressTab(private val activity: Activity, store: Workouts, private val openRun: (Run) -> Unit, private val openDay: (LocalDate) -> Unit) {
    private enum class Count(val title: String, val unit: String) {
        SERIES("Series", "series"), KILOS("Kilos", "kg"), KM("Kilómetros", "km"), MINUTOS("Minutos", "min")
    }

    private val runs = store.runs()
    private val sessions = store.sessions()
    private val coach = Coach(sessions)
    private val sp = store.sp

    private fun dp(value: Int) = Ui.dp(activity, value)
    private fun below(top: Int, height: Int = Ui.WRAP) = MiniUi.below(activity, top, height)

    fun paint(box: LinearLayout) {
        if (runs.isEmpty() && sessions.isEmpty()) {
            box.addView(Ui.text(activity, "Con tus primeros entrenamientos, acá vas a ver cómo avanzás.", 15f, MiniUi.SUB), below(24))
            return
        }
        paintWeeks(box)
        paintRecords(box)
        paintExercises(box)
    }

    // --- Semanas ---

    private fun sum(count: Count, from: Long, until: Long): Float {
        val gym = sessions.filter { it.id in from until until }
        val out = runs.filter { it.id in from until until }
        return when (count) {
            Count.SERIES -> gym.sumOf { it.sets }.toFloat()
            Count.KILOS -> gym.sumOf { it.volume.toLong() }.toFloat()
            Count.KM -> out.sumOf { it.meters } / 1000f
            Count.MINUTOS -> (gym.sumOf { it.seconds } + out.sumOf { it.seconds }) / 60f
        }
    }

    private fun say(count: Count, value: Float) = if (count == Count.KM) "%.1f".format(AR, value) else "%,d".format(AR, value.roundToInt())

    private fun paintWeeks(box: LinearLayout) {
        box.addView(MiniUi.label(activity, "Semana a semana"), below(24))
        val panel = MiniUi.column(activity)
        fun show(count: Count) {
            panel.removeAllViews()
            val monday = Workouts.monday()
            val weeks = (WEEKS - 1 downTo 0).map { monday.minusWeeks(it.toLong()) }
            val values = weeks.map { sum(count, Week.millis(it), Week.millis(it.plusDays(7))) }
            panel.addView(BarChart(activity, values, weeks.map { "${it.dayOfMonth}/${it.monthValue}" }, MiniUi.NAVY) { say(count, it) }, below(12, dp(170)))
            // Se compara hasta este mismo momento de la semana pasada: si no, a mitad de semana siempre parece que se afloja.
            val now = System.currentTimeMillis()
            val before = sum(count, Week.millis(monday.minusDays(7)), now - 7L * 24 * 60 * 60 * 1000)
            val current = values.last()
            val up = current >= before
            panel.addView(MiniUi.row(activity).apply {
                if (current != before) addView(ImageView(context).apply { setImageResource(if (up) R.drawable.l_trending_up else R.drawable.l_trending_down); setColorFilter(if (up) MiniUi.PINK else MiniUi.SUB) },
                    LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
                addView(Ui.text(context, "${say(count, current)} ${count.unit} esta semana. La pasada, a esta altura, ${say(count, before)}.", 14f, MiniUi.SUB), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            }, below(8))
        }
        val first = Count.entries.firstOrNull { it.name == sp.getString(SHOWN, null) } ?: if (sessions.isEmpty()) Count.KM else Count.SERIES
        box.addView(Ui.chips(activity, Count.entries.map { it.title }, first.ordinal) { sp.edit().putString(SHOWN, Count.entries[it].name).apply(); show(Count.entries[it]) }, below(10))
        box.addView(panel)
        show(first)
    }

    // --- Récords ---

    private fun paintRecords(box: LinearLayout) {
        val rows = mutableListOf<android.view.View>()
        runs.maxByOrNull { it.meters }?.let { run ->
            rows += MiniUi.item(activity, R.drawable.l_ruler, "${Fmt.km(run.meters.toDouble())} km", "Salida más larga · ${run.kind.title} · ${TrainActivity.day(run.id)}") { openRun(run) }
        }
        RunKind.entries.forEach { kind ->
            runs.filter { it.kind == kind && it.meters >= 1000 && it.seconds > 0 }.minByOrNull { it.seconds.toDouble() / it.meters }?.let { run ->
                rows += MiniUi.item(activity, kind.glyph, "${Fmt.pace(run.seconds.toDouble(), run.meters.toDouble())} min/km", "Mejor ritmo · ${kind.title} · ${TrainActivity.day(run.id)}") { openRun(run) }
            }
        }
        sessions.filter { it.volume > 0 }.maxByOrNull { it.volume }?.let { gym ->
            rows += MiniUi.item(activity, R.drawable.l_dumbbell, "%,d kg".format(AR, gym.volume), "Más kilos en un día · ${gym.name} · ${TrainActivity.day(gym.id)}") { openDay(gym.day) }
        }
        if (rows.isEmpty()) return
        box.addView(MiniUi.label(activity, "Récords"), below(28))
        rows.forEach { box.addView(it, below(8)) }
    }

    // --- Por ejercicio ---

    private fun paintExercises(box: LinearLayout) {
        // Una vez cada uno, lo último que se hizo primero.
        val names = sessions.flatMap { it.logs }.filter { it.sets.isNotEmpty() }.distinctBy { Moves.of(it.name)?.name ?: Moves.key(it.name) }
        if (names.isEmpty()) return
        box.addView(MiniUi.label(activity, "Por ejercicio"), below(28))
        val list = MiniUi.column(activity)
        box.addView(list)
        fun show(all: Boolean) {
            list.removeAllViews()
            names.take(if (all) names.size else FEW).forEach { list.addView(row(it), below(8)) }
            if (!all && names.size > FEW) list.addView(MiniUi.button(activity, "Ver más", main = false) { show(true) }, below(10))
        }
        show(false)
    }

    private fun row(log: ExerciseLog) = MiniUi.row(activity).apply {
        val history = coach.history(log.name)
        val best = coach.best(log.name)!!
        background = Ui.pressable(MiniUi.FIELD, 0f)
        setPadding(dp(8), dp(6), dp(12), dp(6))
        addView(FigureView(activity, log.name, back = MiniUi.FIELD), LinearLayout.LayoutParams(dp(56), dp(56)))
        addView(MiniUi.column(context).apply {
            addView(Ui.text(context, Moves.of(log.name)?.name ?: log.name, 15f, bold = true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            addView(Ui.text(context, "Récord ${best.label(log.timed)}", 13f, MiniUi.SUB))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        if (history.size > 1) addView(LineChart(context, Curves.of(history, best.kg > 0).first().second, MiniUi.FIELD, plain = true), LinearLayout.LayoutParams(dp(72), dp(36)).apply { marginStart = dp(8) })
        isFocusable = true
        setOnClickListener { GymSheets.about(activity, log.name, coach) }
    }

    /** Lo que se puede mirar de un ejercicio a lo largo del tiempo. */
    object Curves {
        fun of(history: List<Pair<GymSession, ExerciseLog>>, weighted: Boolean): List<Pair<String, List<Pair<LocalDate, Float>>>> {
            // Si un día se hizo dos veces, queda lo mejor.
            fun line(value: (ExerciseLog) -> Float) = history.groupBy { it.first.day }.toSortedMap().map { (day, all) -> day to all.maxOf { value(it.second) } }
            if (!weighted) return listOf("Mejor serie" to line { log -> log.sets.maxOf { it.reps }.toFloat() })
            return listOf(
                "Peso máximo" to line { log -> log.sets.maxOf { it.kg } },
                "1RM estimado" to line { log -> log.sets.maxOf { if (it.kg > 0) it.power - 1000 else 0f } },
                "Kilos movidos" to line { log -> log.sets.map { it.kg * it.reps }.sum() },
            )
        }
    }

    private companion object {
        val AR = Locale("es", "AR")
        const val WEEKS = 8
        const val FEW = 8
        const val SHOWN = "progreso"
    }
}
