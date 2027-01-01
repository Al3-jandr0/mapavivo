package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** El calendario de Entrenar: la semana o el mes, con una mancuerna en los días de gimnasio y el dibujo de la salida en los de cardio. */
class TrainCalendar(private val context: Context, store: Workouts) {
    private val gym = store.sessions().map { it.day }.toSet()
    /** Las formas de salir de cada día, sin repetir. */
    private val cardio = store.runs().groupBy { Coach.day(it.id) }.mapValues { (_, runs) -> runs.map { it.kind }.distinct() }
    private val today = LocalDate.now()

    fun has(day: LocalDate) = day in gym || day in cardio

    private fun dp(value: Int) = Ui.dp(context, value)

    private fun mark(glyph: Int, back: Int) = MiniUi.square(context, glyph, 34, back).apply { setPadding(dp(5), dp(5), dp(5), dp(5)) }

    /** Un día: con las dos cosas, el casillero se parte al medio. */
    private fun cell(day: LocalDate, name: String?, faded: Boolean, tap: (LocalDate) -> Unit) = MiniUi.column(context).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        alpha = if (faded) 0.35f else 1f
        val now = day == today
        if (name != null) addView(Ui.text(context, name, 12f, if (now) Color.WHITE else MiniUi.SUB, bold = now).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(4)) })
        val lift = day in gym
        val kinds = cardio[day].orEmpty()
        addView(FrameLayout(context).apply {
            background = GradientDrawable().apply { setColor(if (lift || kinds.isNotEmpty()) Color.TRANSPARENT else MiniUi.FIELD); if (now) setStroke(dp(2), Color.WHITE) }
            if (now) setPadding(dp(2), dp(2), dp(2), dp(2))
            if (!lift && kinds.isEmpty()) addView(MiniUi.title(context, "${day.dayOfMonth}", 17f, if (day > today) MiniUi.LILAC else MiniUi.SUB).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            else addView(LinearLayout(context).apply {
                if (lift) addView(mark(R.drawable.l_dumbbell, MiniUi.PINK), LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
                // Junto a la mancuerna entra un solo dibujo más.
                kinds.take(if (lift) 1 else 2).forEach { addView(mark(it.glyph, MiniUi.ORANGE), LinearLayout.LayoutParams(0, Ui.MATCH, 1f)) }
                if (childCount > 1) for (i in 0 until childCount) getChildAt(i).setPadding(dp(2), dp(4), dp(2), dp(4))
            }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }, LinearLayout.LayoutParams(Ui.MATCH, dp(36)).apply { marginStart = dp(3); marginEnd = dp(3) })
        contentDescription = day.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", AR)) + ": " +
            (listOfNotNull(if (lift) "gimnasio" else null) + kinds.map { it.title.lowercase() }).joinToString(" y ").ifEmpty { "nada" }
        if (has(day)) { isFocusable = true; setOnClickListener { tap(day) } }
    }

    private fun row(monday: LocalDate, names: Boolean, month: LocalDate?, tap: (LocalDate) -> Unit) = LinearLayout(context).apply {
        (0L..6L).map { monday.plusDays(it) }.forEachIndexed { i, day -> addView(cell(day, if (names) Repeat.NAMES[i] else null, month != null && day.month != month.month, tap), LinearLayout.LayoutParams(0, Ui.WRAP, 1f)) }
    }

    /** Solo la semana, sin nada para tocar. */
    fun week() = row(Workouts.monday(), true, null) { }

    /** [month] es el mes abierto, o null para ver solo esta semana. [open] cambia de una forma a la otra, o de mes. */
    fun view(month: LocalDate?, open: (LocalDate?) -> Unit, tap: (LocalDate) -> Unit): LinearLayout = MiniUi.column(context).apply {
        fun icon(glyph: Int, name: String, action: () -> Unit) = MiniUi.icon(context, glyph, name, action = action)
        addView(MiniUi.row(context).apply {
            if (month != null) addView(icon(R.drawable.l_left, "Mes anterior") { open(month.minusMonths(1)) })
            addView(MiniUi.label(context, (month ?: today).format(DateTimeFormatter.ofPattern("MMMM yyyy", AR))).apply {
                glyph = R.drawable.l_cal
                gravity = if (month != null) Gravity.CENTER else Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            if (month != null) addView(icon(R.drawable.l_right, "Mes siguiente") { open(month.plusMonths(1)) })
            addView(icon(R.drawable.l_chevron_down, if (month != null) "Ver solo la semana" else "Ver el mes") { open(if (month != null) null else today.withDayOfMonth(1)) }.apply { if (month != null) rotation = 180f })
        })
        if (month == null) { addView(row(Workouts.monday(), true, null, tap)); return@apply }
        val first = month.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        generateSequence(first) { it.plusWeeks(1) }.takeWhile { it < month.plusMonths(1) }.forEachIndexed { i, monday ->
            addView(row(monday, i == 0, month, tap), MiniUi.below(context, if (i == 0) 0 else 5))
        }
    }

    private companion object { val AR = Locale("es", "AR") }
}
