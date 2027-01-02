package com.pronectis.mapavivo

import android.app.Activity
import android.app.DatePickerDialog
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Crear o editar una misión o una rutina: el nombre y una fila de casilleros con lo elegido. Tocar uno muestra sus
 * opciones debajo, de a uno por vez.
 */
class MissionSheet private constructor(private val activity: Activity, private val old: Mission?, template: Template?, day: LocalDate?, spot: Pair<Double, Double>? = null, private val saved: (Long?) -> Unit) {
    private enum class Part { WHEN, REPEAT, WHERE, HEARTS, STAT }

    private val routine = old?.routine?.let { HabitStore.byId(activity, it) }
    private val places = PlaceStore.all(activity)
    private val player = Player(activity)
    private val today = LocalDate.now()

    private var due = if (routine != null) null else old?.due ?: day
    private var repeat: Repeat? = routine?.repeat ?: template?.repeat
    private var priority = old?.priority ?: template?.priority ?: 1
    private var stat = old?.stat ?: template?.stat ?: Stat.DEFAULT
    private var placeId = old?.placeId
    private var point = if (old?.placeId == null && old?.lat != null) old.lat to old.lon!! else spot
    /** Al guardar hay que elegir el punto en el mapa. */
    private var pick = false
    private var part: Part? = null

    private val title = Ui.field(activity, "Qué hay que hacer").apply { setText(old?.title ?: template?.title ?: "") }
    private val cells = LinearLayout(activity)
    private val options = MiniUi.column(activity)

    private fun dp(value: Int) = Ui.dp(activity, value)
    private fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }

    private fun show() {
        Ui.sheet(activity, if (old == null) "Nueva misión" else if (routine != null) "Editar rutina" else "Editar misión", 0.8f, dim = true) { dialog, box ->
            box.addView(title)
            box.addView(cells, gap(12))
            box.addView(options, gap(0))
            paint()
            box.addView(LinearLayout(activity).apply {
                addView(Ui.wideButton(activity, "Guardar", Ui.PINK, Ui.DARK) { if (save()) dialog.dismiss() }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                if (routine != null && !old!!.done && old.due!! <= today) addView(Ui.wideButton(activity, "Saltear", Ui.FIELD, Color.WHITE) {
                    HabitStore.skip(activity, old)
                    dialog.dismiss()
                    saved(null)
                }, LinearLayout.LayoutParams(dp(96), Ui.WRAP).apply { marginStart = dp(8) })
                if (old != null) addView(ImageView(activity).apply {
                    setImageResource(R.drawable.l_trash)
                    setColorFilter(Ui.PINK)
                    setPadding(dp(13), dp(13), dp(13), dp(13))
                    background = Ui.pressable(Ui.FIELD, dp(25).toFloat())
                    contentDescription = if (routine != null) "Borrar rutina" else "Borrar misión"
                    isFocusable = true
                    setOnClickListener {
                        if (routine != null) HabitStore.remove(activity, routine.id) else MissionStore.remove(activity, old.id)
                        dialog.dismiss()
                        saved(null)
                    }
                }, LinearLayout.LayoutParams(dp(50), dp(50)).apply { marginStart = dp(8) })
            }, gap(18))
        }
    }

    private fun paint() {
        cells.removeAllViews()
        fun cell(of: Part, icon: Int, name: String, value: String, color: Int = Color.WHITE) {
            val open = part == of
            cells.addView(MiniUi.column(activity).apply {
                gravity = Gravity.CENTER
                background = Ui.pressable(if (open) Ui.LIGHT else Ui.FIELD, dp(16).toFloat())
                setPadding(dp(4), dp(11), dp(4), dp(9))
                contentDescription = "$name: $value"
                isFocusable = true
                addView(ImageView(context).apply { setImageResource(icon); setColorFilter(if (open) Ui.DARK else color) }, LinearLayout.LayoutParams(dp(22), dp(22)))
                addView(Ui.text(context, value, 12f, if (open) Ui.DARK else Color.WHITE).apply {
                    gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(5), 0, 0)
                })
                setOnClickListener { part = if (open) null else of; paint() }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { if (cells.childCount > 0) marginStart = dp(6) })
        }
        val rule = repeat
        if (rule == null) cell(Part.WHEN, R.drawable.l_cal, "Cuándo", due?.let { Mission.dateLabel(it) } ?: "Sin fecha")
        // Un capítulo se cumple una sola vez.
        if (old?.story == null) cell(Part.REPEAT, R.drawable.l_repeat, "Repetir", when {
            rule == null -> "Una vez"
            rule.month > 0 -> "Día ${rule.month}"
            rule.days.size == 7 -> "Diaria"
            rule.days == Repeat.WORK -> "Lun a vie"
            else -> rule.days.sorted().joinToString(" ") { INITIALS[it.ordinal] }
        })
        cell(Part.WHERE, R.drawable.l_pin, "Dónde", if (pick) "A marcar" else places.firstOrNull { it.id == placeId }?.name ?: if (point != null) "En el mapa" else "Sin lugar")
        cell(Part.HEARTS, R.drawable.l_heart, "Prioridad", PRIORITY[priority - 1], Ui.PINK)
        cell(Part.STAT, stat.glyph, "Mejora", player.title(stat), stat.color)

        options.removeAllViews()
        val now = part ?: return
        if (now == Part.WHEN && rule != null) { part = null; return }
        when (now) {
            Part.WHEN -> chooseDay()
            Part.REPEAT -> chooseRepeat()
            Part.WHERE -> {
                val hadPoint = point != null
                val labels = listOf<CharSequence>("Sin lugar", if (hadPoint) "Otro punto" else "Marcar en el mapa") + (if (hadPoint) listOf("Punto marcado") else emptyList()) + places.map { Icons.label(activity, it) }
                val first = if (hadPoint) 3 else 2
                val at = places.indexOfFirst { it.id == placeId }
                options.addView(Ui.chips(activity, labels, if (pick) 1 else if (at >= 0) first + at else if (hadPoint) 2 else 0) {
                    pick = it == 1
                    placeId = places.getOrNull(it - first)?.id
                    if (it == 0) point = null
                    paint()
                }, gap(12))
            }
            Part.HEARTS -> {
                options.addView(Ui.chips(activity, (1..3).map { "${PRIORITY[it - 1]} ${Mission.hearts(it)}" }, priority - 1) { priority = it + 1; paint() }, gap(12))
                options.addView(Ui.text(activity, "Los corazones son la importancia. Esta da ${Pay.mission(priority)} de respeto" +
                    listOf(".", ", y si se atrasa suma estrellas más rápido.", ", y si se atrasa es la que más rápido suma estrellas.")[priority - 1], 13f, Ui.MUTED), gap(10))
            }
            Part.STAT -> options.addView(stats(activity, stat) { stat = it; paint() }, gap(12))
        }
    }

    private fun chooseDay() {
        val known = listOf(null, today, today.plusDays(1))
        options.addView(Ui.chips(activity, listOf("Sin fecha", "Hoy", "Mañana", "Otro día"), if (due in known) known.indexOf(due) else 3) { i ->
            if (i < 3) { due = known[i]; paint() } else {
                val start = due ?: today
                DatePickerDialog(activity, { _, y, m, d -> due = LocalDate.of(y, m + 1, d); paint() }, start.year, start.monthValue - 1, start.dayOfMonth)
                    .apply { setOnCancelListener { paint() } }.show()
            }
        }, gap(12))
    }

    private fun chooseRepeat() {
        val rule = repeat
        options.addView(Ui.chips(activity, listOf("Una vez", "Por semana", "Por mes"), if (rule == null) 0 else if (rule.month > 0) 2 else 1) {
            repeat = when (it) {
                0 -> null
                1 -> rule?.takeIf { old -> old.month == 0 } ?: Repeat.DAILY
                else -> rule?.takeIf { old -> old.month > 0 } ?: Repeat(month = (due ?: today).dayOfMonth)
            }
            paint()
        }, gap(12))
        if (rule == null) return
        if (rule.month > 0) {
            options.addView(Ui.chips(activity, (1..31).map { "$it" }, rule.month - 1) { repeat = Repeat(month = it + 1); paint() }, gap(10))
            return
        }
        options.addView(LinearLayout(activity).apply {
            DayOfWeek.entries.forEach { day ->
                val on = day in rule.days
                addView(Ui.text(context, INITIALS[day.ordinal], 15f, if (on) Ui.DARK else Color.WHITE, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = Ui.pressable(if (on) Ui.LIGHT else Ui.FIELD, dp(14).toFloat())
                    contentDescription = Repeat.NAMES[day.ordinal] + if (on) ", elegido" else ""
                    isFocusable = true
                    setOnClickListener {
                        val days = if (on) rule.days - day else rule.days + day
                        if (days.isNotEmpty()) { repeat = Repeat(days); paint() } // Sin ningún día no sería una rutina.
                    }
                }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (day.ordinal > 0) marginStart = dp(6) })
            }
        }, gap(10))
    }

    private fun save(): Boolean {
        val text = title.text.toString().trim().take(60)
        if (text.isEmpty()) { title.error = "Escribí qué hay que hacer"; return false }
        val spot = point.takeIf { placeId == null }
        val rule = repeat
        val id: Long
        val ok: Boolean
        if (rule == null) {
            id = old?.takeIf { it.routine == null }?.id ?: System.currentTimeMillis()
            ok = MissionStore.put(activity, Mission(id, text, priority, due, placeId, spot?.first, spot?.second, routine == null && old?.done == true, stat, story = old?.story, chapter = old?.chapter ?: 0))
            if (ok && routine != null) HabitStore.remove(activity, routine.id)
        } else {
            id = routine?.id ?: System.currentTimeMillis()
            // Con otros días empieza de nuevo desde hoy: lo que no tocaba antes no puede quedar atrasado.
            val start = routine?.start?.takeIf { routine.repeat == rule } ?: today
            ok = HabitStore.put(activity, Habit(id, text, rule, start, priority, stat, placeId, spot?.first, spot?.second, routine?.done.orEmpty(), routine?.skipped.orEmpty()))
            if (ok && old != null && old.routine == null) MissionStore.remove(activity, old.id)
        }
        if (ok && old == null && routine == null) Sfx.play(Cue.NEW)
        if (ok) saved(id.takeIf { pick }) else Toast.makeText(activity, "Llegaste al máximo de misiones.", Toast.LENGTH_LONG).show()
        return ok
    }

    companion object {
        /** El nombre de cada cantidad de corazones. */
        val PRIORITY = listOf("Común", "Importante", "Urgente")
        private val INITIALS = listOf("L", "M", "X", "J", "V", "S", "D")

        /** [saved] recibe el número de lo guardado si falta marcar su punto en el mapa, o null. */
        fun show(activity: Activity, old: Mission? = null, template: Template? = null, day: LocalDate? = null, saved: (Long?) -> Unit) =
            MissionSheet(activity, old, template, day, null, saved).show()

        /** Una misión nueva en un punto del mapa o en un lugar importante, con el nombre [title] ya puesto. */
        fun at(activity: Activity, title: String, spot: Pair<Double, Double>?, place: Place? = null, saved: (Long?) -> Unit) =
            MissionSheet(activity, null, null, null, spot, saved).apply { this.title.setText(title); placeId = place?.id }.show()

        /** Las cinco estadísticas en una fila, sin tener que deslizar. */
        fun stats(activity: Activity, chosen: Stat, picked: (Stat) -> Unit) = LinearLayout(activity).apply {
            val player = Player(activity)
            Stat.entries.forEachIndexed { i, stat ->
                val on = stat == chosen
                addView(MiniUi.column(context).apply {
                    gravity = Gravity.CENTER
                    background = Ui.pressable(if (on) Ui.LIGHT else Ui.FIELD, Ui.dp(context, 14).toFloat())
                    setPadding(Ui.dp(context, 3), Ui.dp(context, 9), Ui.dp(context, 3), Ui.dp(context, 8))
                    contentDescription = player.title(stat)
                    isSelected = on
                    isFocusable = true
                    addView(ImageView(context).apply { setImageResource(stat.glyph); setColorFilter(if (on) Ui.DARK else stat.color) }, LinearLayout.LayoutParams(Ui.dp(context, 20), Ui.dp(context, 20)))
                    addView(Ui.text(context, player.title(stat), 11f, if (on) Ui.DARK else Color.WHITE).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, Ui.dp(context, 4), 0, 0) })
                    setOnClickListener { picked(stat) }
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { if (i > 0) marginStart = Ui.dp(context, 6) })
            }
        }

        /** Tareas sugeridas, por estadística y de a dos por fila. */
        fun suggest(activity: Activity, picked: (Template) -> Unit) = Ui.sheet(activity, "Sugeridas", 0.7f, dim = true) { dialog, box ->
            val head = MiniUi.column(activity)
            val grid = MiniUi.column(activity)
            fun dp(value: Int) = Ui.dp(activity, value)
            fun paint(stat: Stat) {
                head.removeAllViews()
                head.addView(stats(activity, stat, ::paint))
                grid.removeAllViews()
                Template.all.filter { it.stat == stat }.chunked(2).forEach { pair ->
                    val row = LinearLayout(activity)
                    pair.forEachIndexed { i, template ->
                        row.addView(LinearLayout(activity).apply {
                            gravity = Gravity.CENTER_VERTICAL
                            background = Ui.pressable(Ui.FIELD, dp(16).toFloat())
                            setPadding(dp(12), 0, dp(10), 0)
                            minimumHeight = dp(60)
                            isFocusable = true
                            addView(ImageView(context).apply { setImageResource(template.glyph); setColorFilter(stat.color) }, LinearLayout.LayoutParams(dp(22), dp(22)))
                            addView(MiniUi.column(context).apply {
                                addView(Ui.text(context, template.title, 14f).apply { maxLines = 2 })
                                template.repeat?.let { addView(Ui.text(context, it.label, 12f, Ui.MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }) }
                            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
                            setOnClickListener { dialog.dismiss(); picked(template) }
                        }, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (i > 0) marginStart = dp(8) })
                    }
                    if (pair.size == 1) row.addView(View(activity), LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { marginStart = dp(8) })
                    grid.addView(row, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
                }
            }
            box.addView(head)
            box.addView(grid, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
            paint(Stat.entries.first())
        }
    }
}
