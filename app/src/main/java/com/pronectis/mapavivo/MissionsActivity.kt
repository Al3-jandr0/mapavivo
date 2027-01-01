package com.pronectis.mapavivo

import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.provider.CalendarContract
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.concurrent.thread

/** Miniapp de misiones: la semana, el mes, las rutinas y la lista completa. */
class MissionsActivity : Activity() {
    private enum class Tab(val title: String) { WEEK("Semana"), MONTH("Mes"), ROUTINES("Rutinas"), ALL("Todas") }

    private lateinit var box: LinearLayout
    private var tab = Tab.WEEK
    /** Un día de la semana o el mes que se está mirando. */
    private var shown = LocalDate.now()
    /** El día tocado: en la semana, null muestra todos. */
    private var picked: LocalDate? = null
    private var today = LocalDate.now()

    private var missions: List<Mission> = emptyList()
    private var routines: List<Routine> = emptyList()
    private var places: List<Place> = emptyList()
    private var events: List<AgendaEvent> = emptyList()
    private var loading = 0

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MissionStore.migrate(this)
        tab = Tab.entries.firstOrNull { it.name == getPreferences(MODE_PRIVATE).getString("vista", null) } ?: Tab.WEEK
        if (tab == Tab.MONTH) picked = today
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(MiniUi.NAVY); addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(16) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        if (today != LocalDate.now()) { today = LocalDate.now(); shown = today; picked = if (tab == Tab.MONTH) today else null }
        reload()
    }

    private fun reload() {
        missions = MissionStore.all(this)
        routines = RoutineStore.all(this)
        places = PlaceStore.all(this)
        paint()
        loadEvents()
    }

    private fun range(): Pair<LocalDate, LocalDate> = if (tab == Tab.MONTH) {
        val first = shown.withDayOfMonth(1)
        first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) to first.with(TemporalAdjusters.lastDayOfMonth()).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    } else shown.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusDays(6) }

    private fun loadEvents() {
        if ((tab != Tab.WEEK && tab != Tab.MONTH) || !CalendarLink.showing(this)) { if (events.isNotEmpty()) { events = emptyList(); paint() }; return }
        val (from, to) = range()
        val turn = ++loading
        thread {
            val found = CalendarLink.events(this, from, to)
            runOnUiThread { if (!isDestroyed && turn == loading) { events = found; paint() } }
        }
    }

    // --- Datos ---

    private fun isLate(mission: Mission) = !mission.done && mission.due != null && mission.due < today

    /** Lo que quedó de antes de hoy sin hacer, también de las rutinas. */
    private fun late() = (missions.filter(::isLate) + routines.mapNotNull { it.pending(today) }.filter(::isLate)).sortedBy { it.due }

    private fun on(day: LocalDate): List<Mission> =
        (missions.filter { it.due == day } + routines.filter { it.on(day) && day !in it.skipped }.map { it.mission(day) }).sortedWith(compareBy({ it.done }, { -it.priority }))

    // --- Pantalla ---

    private fun paint() {
        box.removeAllViews()
        box.addView(MiniUi.row(this).apply {
            addView(MiniUi.title(context, "MISIONES", 40f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(icon(R.drawable.l_cal, "Calendario del teléfono", if (CalendarLink.showing(context) || CalendarLink.target(context) != 0L) MiniUi.ORANGE else MiniUi.SUB, ::openCalendar))
            addView(icon(R.drawable.l_bulb, "Sugeridas", MiniUi.SUB) { MissionSheet.suggest(this@MissionsActivity) { edit(null, it) } })
            addView(icon(R.drawable.l_plus, "Nueva misión", MiniUi.PINK) { edit(null, null, picked?.takeIf { it >= today }) })
        })
        box.addView(LinearLayout(this).apply {
            Tab.entries.forEach { option ->
                val on = option == tab
                addView(Ui.text(context, option.title, 14f, if (on) MiniUi.NAVY else Color.WHITE, bold = on).apply {
                    gravity = Gravity.CENTER
                    background = Ui.pressable(if (on) MiniUi.PINK else MiniUi.FIELD, 0f)
                    isSelected = on
                    isFocusable = true
                    setOnClickListener {
                        if (on) return@setOnClickListener
                        tab = option
                        shown = today
                        picked = if (option == Tab.MONTH) today else null
                        getPreferences(MODE_PRIVATE).edit().putString("vista", option.name).apply()
                        paint()
                        loadEvents()
                    }
                }, LinearLayout.LayoutParams(0, dp(44), 1f))
            }
        }, MiniUi.below(this, 14))
        when (tab) {
            Tab.WEEK -> paintWeek()
            Tab.MONTH -> paintMonth()
            Tab.ROUTINES -> paintRoutines()
            Tab.ALL -> paintAll()
        }
    }

    private fun icon(glyph: Int, name: String, color: Int, action: () -> Unit) = ImageView(this).apply {
        setImageResource(glyph)
        setColorFilter(color)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = Ui.pressable(MiniUi.NAVY, 0f)
        contentDescription = name
        tooltipText = name
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        setOnClickListener { action() }
    }

    /** Flechas para pasar de semana o de mes; tocar el nombre vuelve a hoy. */
    private fun pager(name: String, move: (Long) -> LocalDate) = MiniUi.row(this).apply {
        fun go(day: LocalDate) { shown = day; picked = if (tab == Tab.MONTH) (if (day.month == today.month && day.year == today.year) today else day.withDayOfMonth(1)) else null; events = emptyList(); paint(); loadEvents() }
        addView(icon(R.drawable.l_left, "Anterior", Color.WHITE) { go(move(-1)) })
        addView(MiniUi.title(context, name.uppercase(), 20f).apply { gravity = Gravity.CENTER; minHeight = dp(46); setOnClickListener { go(today) } }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        addView(icon(R.drawable.l_right, "Siguiente", Color.WHITE) { go(move(1)) })
    }

    /** Casillero de un día: número y hasta tres puntos con lo que hay. */
    private fun dayCell(day: LocalDate, faded: Boolean, tap: () -> Unit) = MiniUi.column(this).apply {
        val list = on(day)
        val chosen = day == picked
        gravity = Gravity.CENTER
        background = Ui.pressable(if (chosen) MiniUi.FIELD else MiniUi.NAVY, 0f)
        alpha = if (faded) 0.4f else 1f
        addView(MiniUi.title(context, "${day.dayOfMonth}", 20f, if (day == today) MiniUi.NAVY else Color.WHITE).apply {
            gravity = Gravity.CENTER
            if (day == today) background = Ui.rounded(MiniUi.PINK, dp(15).toFloat())
        }, LinearLayout.LayoutParams(dp(30), dp(30)))
        val dots = list.map { if (it.done) MiniUi.LILAC else if (day < today) MiniUi.ORANGE else MiniUi.PINK } + events.filter { it.day == day }.map { AGENDA }
        addView(MiniUi.row(context).apply {
            gravity = Gravity.CENTER
            dots.take(3).forEach { color -> addView(View(context).apply { background = Ui.rounded(color, dp(3).toFloat()) }, LinearLayout.LayoutParams(dp(5), dp(5)).apply { marginStart = dp(1); marginEnd = dp(1) }) }
        }, LinearLayout.LayoutParams(Ui.MATCH, dp(10)))
        contentDescription = day.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", AR)) + ": ${list.size} misiones"
        isFocusable = true
        setOnClickListener { tap() }
    }

    private fun names() = LinearLayout(this).apply {
        Repeat.NAMES.forEach { addView(Ui.text(context, it, 12f, MiniUi.SUB).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f)) }
    }

    private fun header(text: String, color: Int = MiniUi.SOFT_PINK) = box.addView(MiniUi.label(this, text, color), MiniUi.below(this, 20))

    private fun paintWeek() {
        val (from, to) = range()
        val name = if (from.month == to.month) "${from.dayOfMonth} al ${to.format(DAY)}" else "${from.format(DAY)} al ${to.format(DAY)}"
        box.addView(pager(name) { shown.plusWeeks(it) }, MiniUi.below(this, 8))
        box.addView(names(), MiniUi.below(this, 2))
        box.addView(LinearLayout(this).apply {
            (0L..6L).forEach { i -> from.plusDays(i).let { day -> addView(dayCell(day, false) { picked = if (picked == day) null else day; paint() }, LinearLayout.LayoutParams(0, dp(50), 1f)) } }
        }, MiniUi.below(this, 2))

        val one = picked
        if (one != null) { paintDay(one, always = true); return }
        val late = if (today in from..to) late() else emptyList()
        if (late.isNotEmpty()) { header("Atrasadas", MiniUi.ORANGE); late.forEach { box.addView(row(it, date = true), MiniUi.below(this, 8)) } }
        var any = late.isNotEmpty()
        val shownLate = late.map { it.id }.toSet()
        (0L..6L).forEach { any = paintDay(from.plusDays(it), always = false, skip = shownLate) || any }
        val free = if (today in from..to) missions.filter { !it.done && it.due == null }.sortedBy { -it.priority } else emptyList()
        if (free.isNotEmpty()) { header("Sin fecha"); free.forEach { box.addView(row(it), MiniUi.below(this, 8)) } }
        if (!any && free.isEmpty()) empty("Semana libre.")
    }

    private fun paintMonth() {
        val (from, to) = range()
        box.addView(pager(shown.format(DateTimeFormatter.ofPattern("MMMM yyyy", AR))) { shown.withDayOfMonth(1).plusMonths(it) }, MiniUi.below(this, 8))
        box.addView(names(), MiniUi.below(this, 2))
        generateSequence(from) { it.plusWeeks(1) }.takeWhile { it <= to }.forEach { monday ->
            box.addView(LinearLayout(this).apply {
                (0L..6L).forEach { i -> monday.plusDays(i).let { day -> addView(dayCell(day, day.month != shown.month) { picked = day; paint() }, LinearLayout.LayoutParams(0, dp(48), 1f)) } }
            })
        }
        picked?.let { paintDay(it, always = true) }
    }

    /** Título del día con sus misiones y su agenda. Devuelve si había algo. */
    private fun paintDay(day: LocalDate, always: Boolean, skip: Set<Long> = emptySet()): Boolean {
        val list = on(day).filter { it.id !in skip }
        val agenda = events.filter { it.day == day }
        if (!always && list.isEmpty() && agenda.isEmpty()) return false
        header(if (day == today) "Hoy" else if (day == today.plusDays(1)) "Mañana" else day.format(DateTimeFormatter.ofPattern("EEEE d", AR)), if (day == today) MiniUi.PINK else MiniUi.SUB)
        agenda.forEach { box.addView(agendaRow(it), MiniUi.below(this, 8)) }
        list.forEach { box.addView(row(it), MiniUi.below(this, 8)) }
        if (list.isEmpty() && agenda.isEmpty()) box.addView(Ui.text(this, "Nada anotado.", 15f, MiniUi.SUB), MiniUi.below(this, 8))
        return true
    }

    private fun agendaRow(event: AgendaEvent) = MiniUi.row(this).apply {
        background = Ui.pressable(MiniUi.NAVY, 0f)
        minimumHeight = dp(40)
        addView(View(context).apply { setBackgroundColor(event.color) }, LinearLayout.LayoutParams(dp(4), dp(28)).apply { marginEnd = dp(12) })
        addView(Ui.text(context, event.title, 15f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        event.time?.let { addView(Ui.text(context, it.format(DateTimeFormatter.ofPattern("HH:mm")), 13f, MiniUi.SUB)) }
        setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))) } catch (_: RuntimeException) { toast("No se pudo abrir el calendario.") }
        }
    }

    /** Una misión en un renglón: casillero para cumplirla, nombre, y lo demás solo con dibujos. */
    private fun row(mission: Mission, date: Boolean = false) = MiniUi.row(this).apply {
        background = Ui.pressable(MiniUi.FIELD, 0f)
        addView(ImageView(context).apply {
            val side = dp(24)
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = android.graphics.drawable.GradientDrawable().apply { setStroke(dp(2), if (mission.done) MiniUi.LILAC else MiniUi.PINK); if (mission.done) setColor(MiniUi.LILAC) }
            if (mission.done) { setImageResource(R.drawable.l_check); setColorFilter(MiniUi.NAVY) }
            layoutParams = LinearLayout.LayoutParams(side, side)
        }.let { mark ->
            // El casillero es chico, pero se toca en un área cómoda.
            LinearLayout(context).apply {
                gravity = Gravity.CENTER
                addView(mark)
                contentDescription = (if (mission.done) "Reabrir " else "Cumplir ") + mission.title
                isFocusable = true
                setOnClickListener { toggle(mission) }
            }
        }, LinearLayout.LayoutParams(dp(50), dp(50)))
        addView(Ui.text(context, mission.title, 16f, if (mission.done) MiniUi.SUB else Color.WHITE).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(8), dp(8), dp(8))
            if (mission.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (date && mission.due != null) addView(Ui.text(context, mission.due.format(DAY), 13f, MiniUi.ORANGE).apply { setPadding(0, 0, dp(8), 0) })
        fun mini(glyph: Int, color: Int) = addView(ImageView(context).apply { setImageResource(glyph); setColorFilter(color) }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(8) })
        if (mission.routine != null) mini(R.drawable.l_repeat, MiniUi.SUB)
        val place = places.firstOrNull { it.id == mission.placeId }
        if (place != null) mini(place.kind.glyph, place.kind.color) else if (mission.lat != null) mini(R.drawable.l_pin, MiniUi.SUB)
        addView(Ui.text(context, Mission.hearts(mission.priority), 13f, MiniUi.PINK).apply { setPadding(0, 0, dp(12), 0) })
        setOnClickListener { edit(mission) }
    }

    private fun toggle(mission: Mission) {
        if (mission.done) MissionStore.reopen(this, mission)
        else if (mission.routine != null && mission.due!! > today) { toast("Todavía no toca."); return }
        else toast("¡Misión cumplida! " + Player.news(this, MissionStore.complete(this, mission)))
        reload()
    }

    private fun paintRoutines() {
        if (routines.isEmpty()) {
            empty("Lo que repetís: gimnasio, estudio, cuentas.")
            box.addView(MiniUi.button(this, "Ver sugeridas", main = true) { MissionSheet.suggest(this) { edit(null, it) } }, MiniUi.below(this, 14))
            return
        }
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        routines.forEach { routine ->
            box.addView(MiniUi.column(this).apply {
                background = Ui.pressable(MiniUi.FIELD, 0f)
                setPadding(dp(12), dp(10), dp(12), dp(12))
                addView(MiniUi.row(context).apply {
                    addView(ImageView(context).apply { setImageResource(routine.stat.glyph); setColorFilter(routine.stat.color) }, LinearLayout.LayoutParams(dp(20), dp(20)))
                    addView(Ui.text(context, routine.title, 16f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
                    val streak = routine.streak(today)
                    addView(Ui.text(context, if (routine.repeat.month > 0) "Día ${routine.repeat.month}" else if (streak > 1) "$streak seguidas" else "", 13f, if (streak > 1) MiniUi.ORANGE else MiniUi.SUB))
                })
                if (routine.repeat.month == 0) addView(LinearLayout(context).apply {
                    (0L..6L).forEach { i ->
                        val day = monday.plusDays(i)
                        val done = day in routine.done
                        val falls = routine.repeat.falls(day)
                        addView(Ui.text(context, Repeat.NAMES[i.toInt()], 12f, if (done) MiniUi.NAVY else if (falls) Color.WHITE else MiniUi.LILAC, bold = done).apply {
                            gravity = Gravity.CENTER
                            background = android.graphics.drawable.GradientDrawable().apply { if (done) setColor(MiniUi.PINK) else if (falls) setStroke(dp(1), MiniUi.LILAC) }
                            contentDescription = Repeat.NAMES[i.toInt()] + if (done) ": hecha" else if (falls) ": toca" else ""
                        }, LinearLayout.LayoutParams(0, dp(28), 1f).apply { if (i > 0) marginStart = dp(4) })
                    }
                }, MiniUi.below(context, 10))
                setOnClickListener { edit(routine.pending(today) ?: routine.mission(today).copy(done = true)) }
            }, MiniUi.below(this, 10))
        }
    }

    private fun paintAll() {
        val (done, open) = missions.partition { it.done }
        val late = late()
        if (late.isNotEmpty()) { header("Atrasadas", MiniUi.ORANGE); late.forEach { box.addView(row(it, date = true), MiniUi.below(this, 8)) } }
        val next = open.filter { it.due != null && it.due >= today }.sortedBy { it.due }
        if (next.isNotEmpty()) { header("Próximas"); next.forEach { box.addView(row(it, date = true), MiniUi.below(this, 8)) } }
        val free = open.filter { it.due == null }.sortedBy { -it.priority }
        if (free.isNotEmpty()) { header("Sin fecha"); free.forEach { box.addView(row(it), MiniUi.below(this, 8)) } }
        if (late.isEmpty() && open.isEmpty()) empty("Sin pendientes.")
        if (done.isEmpty()) return
        header("Cumplidas", MiniUi.SUB)
        done.reversed().forEach { box.addView(row(it), MiniUi.below(this, 8)) }
        box.addView(MiniUi.button(this, "Limpiar cumplidas", main = false) { MissionStore.save(this, MissionStore.all(this).filter { !it.done }); reload() }, MiniUi.below(this, 14))
    }

    private fun empty(text: String) = box.addView(Ui.text(this, text, 15f, MiniUi.SUB), MiniUi.below(this, 20))

    private fun edit(mission: Mission?, template: Template? = null, day: LocalDate? = null) = MissionSheet.show(this, mission, template, day) { spot ->
        if (spot != null) startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SPOT, spot))
        reload()
    }

    // --- Calendario del teléfono ---

    private fun openCalendar() {
        if (!CalendarLink.allowed(this)) {
            Ui.sheet(this, "Google Calendar", 0.5f, dim = true) { dialog, sheet ->
                sheet.addView(Ui.text(this, "Mirá tu agenda junto a tus misiones, y pasá las misiones a tu calendario si querés.", 15f, Ui.MUTED))
                sheet.addView(Ui.wideButton(this, "Vincular", Ui.PINK, Ui.DARK) { dialog.dismiss(); requestPermissions(CalendarLink.PERMISSIONS, REQ_CALENDAR) }, MiniUi.below(this, 16))
            }
            return
        }
        val calendars = CalendarLink.calendars(this)
        Ui.sheet(this, "Google Calendar", 0.6f, dim = true) { _, sheet ->
            sheet.addView(Switch(this).apply {
                text = "Ver mi agenda acá"
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = dp(50)
                isChecked = CalendarLink.showing(context)
                setOnCheckedChangeListener { _, on -> CalendarLink.show(context, on); paint(); loadEvents() }
            }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            sheet.addView(Ui.text(this, "Pasar mis misiones a", 16f), MiniUi.below(this, 12))
            if (calendars.isEmpty()) {
                sheet.addView(Ui.text(this, "No hay calendarios en este teléfono. Abrí la app Google Calendar, entrá con tu cuenta y volvé.", 14f, Ui.MUTED), MiniUi.below(this, 8))
            } else {
                // Dos cuentas pueden tener un calendario con el mismo nombre.
                val repeated = calendars.groupingBy { it.name }.eachCount()
                sheet.addView(Ui.chips(this, listOf("Ninguno") + calendars.map { if (repeated.getValue(it.name) > 1) "${it.name} (${it.account})" else it.name },
                    calendars.indexOfFirst { it.id == CalendarLink.target(this) } + 1) { CalendarLink.setTarget(this, if (it == 0) 0 else calendars[it - 1].id); paint() }, MiniUi.below(this, 10))
                sheet.addView(Ui.text(this, "Pasan las que tienen fecha y las rutinas. Si elegís Ninguno, se borran de ahí.", 13f, Ui.MUTED), MiniUi.below(this, 10))
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_CALENDAR) return
        if (CalendarLink.allowed(this)) { CalendarLink.show(this, true); openCalendar(); reload() } else toast("Sin el permiso de calendario no se puede vincular.")
    }

    private companion object {
        const val REQ_CALENDAR = 7
        val AR = Locale("es", "AR")
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", AR)
        val AGENDA = 0xFF4FE0E6.toInt()
    }
}
