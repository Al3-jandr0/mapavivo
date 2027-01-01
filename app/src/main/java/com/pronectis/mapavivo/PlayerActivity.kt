package com.pronectis.mapavivo

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** La ficha de jugador: nivel por edad, rango por respeto, estadísticas y lo último que se ganó. */
class PlayerActivity : Activity() {
    private lateinit var player: Player
    private lateinit var box: LinearLayout
    private var allGains = false

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = Player(this)
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(MiniUi.NAVY); addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(16) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        player.count(Workouts(this))
        paint()
    }

    private fun number(value: Int) = "%,d".format(AR, value)

    private fun bar(part: Float, color: Int) = FrameLayout(this).apply {
        setBackgroundColor(MiniUi.FIELD)
        addView(View(context).apply { setBackgroundColor(color); pivotX = 0f; scaleX = part.coerceIn(0f, 1f) }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
    }

    private fun paint() {
        val today = LocalDate.now()
        val gains = player.gains()
        val respect = gains.sumOf { it.respect }
        val rank = Rank.of(respect)
        box.removeAllViews()
        box.addView(MiniUi.title(this, "FICHA", 40f))

        // Nivel: la edad.
        val birth = player.birth
        val years = birth?.let { ChronoUnit.YEARS.between(it, today).toInt() }
        box.addView(MiniUi.row(this).apply {
            addView(MiniUi.title(context, years?.toString() ?: "?", 44f).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(MiniUi.FIELD); setStroke(dp(4), rank.color) }
            }, LinearLayout.LayoutParams(dp(84), dp(84)))
            addView(MiniUi.column(context).apply {
                addView(MiniUi.label(context, rank.title, rank.color))
                if (birth == null || years == null) {
                    addView(MiniUi.title(context, "TU NIVEL ES TU EDAD", 26f))
                } else {
                    val before = birth.plusYears(years.toLong())
                    val next = birth.plusYears(years + 1L)
                    val left = ChronoUnit.DAYS.between(today, next)
                    addView(MiniUi.title(context, "NIVEL $years", 32f))
                    addView(bar(ChronoUnit.DAYS.between(before, today).toFloat() / ChronoUnit.DAYS.between(before, next), MiniUi.PINK), MiniUi.below(context, 6, dp(8)))
                    addView(Ui.text(context, if (left == 1L) "Falta 1 día para el nivel ${years + 1}" else "Faltan $left días para el nivel ${years + 1}", 13f, MiniUi.SUB), MiniUi.below(context, 5))
                }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(16) })
            if (birth != null) { contentDescription = "Cambiar la fecha de nacimiento"; setOnClickListener { askBirth() } }
        }, MiniUi.below(this, 18))
        if (birth == null) box.addView(MiniUi.button(this, "Poner mi fecha de nacimiento", main = true, ::askBirth), MiniUi.below(this, 14))
        else if (years != null && years > 0 && ChronoUnit.DAYS.between(birth.plusYears(years.toLong()), today) < BIRTHDAY_DAYS) paintYear(birth.plusYears(years.toLong()), years, gains)

        val open = MissionStore.open(this)
        val stars = Stars.of(open, player.rests(), today)
        if (player.resting) {
            box.addView(MiniUi.item(this, R.drawable.l_home, "Estás en el Refugio", "Las estrellas y las estadísticas no se mueven. Tocá para salir.") { player.resting = false; paint() }, MiniUi.below(this, 16))
        } else if (stars > 0) {
            val late = open.count { it.due != null && it.due < today }
            box.addView(MiniUi.column(this).apply {
                background = Ui.pressable(MiniUi.FIELD, 0f)
                setPadding(dp(14), dp(10), dp(14), dp(12))
                addView(Ui.text(context, android.text.SpannableString(Stars.text(Stars.MAX)).apply {
                    // Cada estrella ocupa dos caracteres, por la marca que pide el dibujo de texto.
                    setSpan(android.text.style.ForegroundColorSpan(MiniUi.LILAC), stars * 2, length, 0)
                }, 28f, MiniUi.ORANGE))
                addView(Ui.text(context, if (late == 1) "Tenés 1 misión atrasada. Cumplila o pasala a otro día." else "Tenés $late misiones atrasadas. Cumplilas o pasalas a otro día.", 14f, MiniUi.SUB))
                contentDescription = "$stars de ${Stars.MAX} estrellas"
                setOnClickListener { startActivity(MiniApp.MISIONES.intent(context)) }
            }, MiniUi.below(this, 16))
        }

        // Rango: el respeto.
        box.addView(MiniUi.label(this, "Respeto"), MiniUi.below(this, 28))
        box.addView(MiniUi.title(this, number(respect), 46f), MiniUi.below(this, 2))
        val next = rank.next
        if (next != null) {
            box.addView(bar((respect - rank.respect).toFloat() / (next.respect - rank.respect), rank.color), MiniUi.below(this, 8, dp(12)))
            box.addView(Ui.text(this, "Faltan ${number(next.respect - respect)} para ${next.title}", 14f, MiniUi.SUB), MiniUi.below(this, 8))
        } else box.addView(Ui.text(this, "Llegaste al rango más alto.", 14f, MiniUi.SUB), MiniUi.below(this, 6))

        box.addView(MiniUi.label(this, "Estadísticas"), MiniUi.below(this, 28))
        player.levels(today, gains).forEach { (stat, level) ->
            box.addView(MiniUi.row(this).apply {
                background = Ui.pressable(MiniUi.NAVY, 0f)
                minimumHeight = dp(48)
                addView(MiniUi.square(context, stat.glyph, 32, MiniUi.FIELD, stat.color), LinearLayout.LayoutParams(dp(32), dp(32)))
                addView(Ui.text(context, player.title(stat), 16f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                    LinearLayout.LayoutParams(dp(124), Ui.WRAP).apply { marginStart = dp(12) })
                addView(bar(level.value / 100, stat.color), LinearLayout.LayoutParams(0, dp(10), 1f))
                addView(MiniUi.title(context, "${level.shown}", 24f).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(42), Ui.WRAP))
                contentDescription = "${player.title(stat)}: ${level.shown} de 100"
                setOnClickListener { openStat(stat, level) }
            }, MiniUi.below(this, 6))
        }

        box.addView(MiniUi.label(this, "Lo último que ganaste"), MiniUi.below(this, 28))
        paintGains(gains)
        if (!player.resting) box.addView(MiniUi.item(this, R.drawable.l_home, "Refugio", "Para vacaciones o enfermedad: congela estrellas y estadísticas") { askRest() }, MiniUi.below(this, 28))
    }

    private fun askRest() = Ui.sheet(this, "Refugio", 0.5f, dim = true) { dialog, sheet ->
        sheet.addView(Ui.text(this, "Mientras estés en el Refugio no aparecen estrellas y las estadísticas no bajan. Lo que hagas suma igual. Salís cuando quieras desde la ficha.", 15f, Ui.MUTED))
        sheet.addView(Ui.wideButton(this, "Entrar al Refugio", Ui.PINK, Ui.DARK) { player.resting = true; dialog.dismiss(); paint() }, gap(16))
    }

    private fun paintGains(gains: List<Gain>) {
        if (gains.isEmpty()) {
            box.addView(Ui.text(this, "Cumplí una misión o entrená para empezar a sumar. Entrenar suma desde 15 minutos de gimnasio o 1 km de salida.", 15f, MiniUi.SUB), MiniUi.below(this, 8))
            return
        }
        gains.reversed().take(if (allGains) MAX_GAINS else SHORT).forEach { gain ->
            box.addView(MiniUi.row(this).apply {
                addView(MiniUi.column(context).apply {
                    addView(Ui.text(context, gain.name, 16f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                    addView(Ui.text(context, "${day(gain.day)} · ${player.title(gain.stat)}", 13f, MiniUi.SUB))
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(MiniUi.title(context, "+${gain.respect}", 24f, gain.stat.color))
            }, MiniUi.below(this, 12))
        }
        if (!allGains && gains.size > SHORT) box.addView(MiniUi.button(this, "Ver más", main = false) { allGains = true; paint() }, MiniUi.below(this, 14))
    }

    /** Resumen del año que terminó en el cumpleaños [birthday]. */
    private fun paintYear(birthday: LocalDate, level: Int, gains: List<Gain>) {
        val start = birthday.minusYears(1)
        val year = gains.filter { it.day >= start && it.day < birthday }
        val meters = Workouts(this).runs().filter { run -> year.any { it.id == "s${run.id}" } }.sumOf { it.meters }
        val now = player.levels(birthday.minusDays(1), gains)
        val before = player.levels(start.minusDays(1), gains)
        box.addView(MiniUi.column(this).apply {
            setBackgroundColor(MiniUi.FIELD)
            setPadding(dp(14), dp(12), dp(14), dp(14))
            addView(MiniUi.label(context, "Feliz cumpleaños", MiniUi.ORANGE))
            addView(MiniUi.title(context, "SUBISTE AL NIVEL $level", 28f))
            addView(LinearLayout(context).apply {
                addView(MiniUi.stat(context, "${year.count { it.id.startsWith("m") }}", "misiones", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(MiniUi.stat(context, Fmt.km(meters.toDouble()), "kilómetros", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(MiniUi.stat(context, number(year.sumOf { it.respect }), "respeto", 28f))
            }, MiniUi.below(context, 10))
            val rises = Stat.entries.map { it to (now.getValue(it).value - before.getValue(it).value).roundToInt() }.filter { it.second != 0 }
            if (rises.isNotEmpty()) addView(Ui.text(context, rises.joinToString(" · ") { (stat, n) -> "${player.title(stat)} ${if (n > 0) "+" else "−"}${kotlin.math.abs(n)}" }, 14f), MiniUi.below(context, 10))
        }, MiniUi.below(this, 16))
    }

    private fun day(date: LocalDate): String = when (date) {
        LocalDate.now() -> "Hoy"
        LocalDate.now().minusDays(1) -> "Ayer"
        else -> date.format(DateTimeFormatter.ofPattern(if (date.year == LocalDate.now().year) "EEE d MMM" else "d MMM yyyy", AR))
    }

    private fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }

    private fun askBirth() {
        Ui.sheet(this, "Fecha de nacimiento", 0.6f, dim = true) { dialog, sheet ->
            sheet.addView(Ui.text(this, "Tu nivel es tu edad y sube en cada cumpleaños. La fecha queda en este teléfono y en tu copia de seguridad.", 15f, Ui.MUTED))
            val field = Ui.field(this, "Día/mes/año").apply {
                inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE
                player.birth?.let { setText(it.format(DateTimeFormatter.ofPattern("d/M/yyyy"))) }
            }
            sheet.addView(field, gap(14))
            sheet.addView(Ui.wideButton(this, "Guardar", Ui.PINK, Ui.DARK) {
                val date = Player.parseBirth(field.text.toString())
                if (date == null) { field.error = "Escribila así: 24/10/1990"; return@wideButton }
                player.birth = date
                dialog.dismiss()
                paint()
            }, gap(16))
        }
    }

    private fun openStat(stat: Stat, level: Level) {
        Ui.sheet(this, player.title(stat), 0.7f, dim = true) { dialog, sheet ->
            sheet.addView(Ui.text(this, "Sube con: ${stat.from}.", 15f, Ui.MUTED))
            val falls = level.fallsFrom
            if (falls != null && level.shown > 0) {
                val floor = (level.best * Pay.FLOOR).roundToInt()
                sheet.addView(Ui.text(this, "Ahora ${level.shown}, mejor marca ${level.best.roundToInt()}. " +
                    if (level.shown <= floor) "No baja más que eso."
                    else if (falls <= LocalDate.now()) "Está bajando 1 punto por semana, hasta $floor."
                    else "Si no hacés nada, empieza a bajar el ${falls.format(DateTimeFormatter.ofPattern("d 'de' MMMM", AR))}, 1 punto por semana.", 15f), gap(10))
            }
            sheet.addView(Ui.text(this, "Nombre", 13f, Ui.MUTED), gap(16))
            val field = Ui.field(this, stat.title).apply { setText(player.title(stat)) }
            sheet.addView(field, gap(8))
            sheet.addView(Ui.wideButton(this, "Guardar nombre", Ui.PINK, Ui.DARK) {
                player.rename(stat, field.text.toString().trim().take(16))
                dialog.dismiss()
                paint()
            }, gap(14))
        }
    }

    private companion object {
        val AR = Locale("es", "AR")
        const val SHORT = 6
        const val MAX_GAINS = 200
        /** El resumen del año se ve en el cumpleaños y los días que siguen. */
        const val BIRTHDAY_DAYS = 7
    }
}
