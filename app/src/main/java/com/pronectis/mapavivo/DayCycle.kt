package com.pronectis.mapavivo

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Color
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalTime

/** Paletas según la hora: cada momento del día tiene la suya y una hora de comienzo. Viene apagado. */
data class DayCycle(val on: Boolean, val moments: List<Moment>) {
    /** [start]: minutos desde la medianoche. */
    data class Moment(val name: String, val start: Int, val world: World)

    /** El momento de ahora: el último que empezó. Antes del primero del día, sigue el último de ayer. */
    fun now(time: LocalTime = LocalTime.now()): Int {
        val minute = time.hour * 60 + time.minute
        val order = moments.indices.sortedBy { moments[it].start }
        return order.lastOrNull { moments[it].start <= minute } ?: order.last()
    }

    fun with(at: Int, moment: Moment) = copy(moments = moments.toMutableList().also { it[at] = moment })

    fun save(context: Context) {
        val list = JSONArray(moments.map { JSONObject().put("desde", it.start).put("paleta", it.world.file) })
        Prefs(context).sp.edit().putString(Prefs.KEY_CYCLE, JSONObject().put("activo", on).put("momentos", list).toString()).apply()
    }

    companion object {
        private val USUAL = listOf(
            Moment("Mañana", 6 * 60, World.VICE_SUNSET),
            Moment("Día", 10 * 60, World.LEONIDA_MISIONES),
            Moment("Atardecer", 19 * 60, World.VICE_SUNSET),
            Moment("Noche", 21 * 60, World.LEONIDA_NOCHE),
        )

        fun load(context: Context): DayCycle {
            val text = Prefs(context).sp.getString(Prefs.KEY_CYCLE, null) ?: return DayCycle(false, USUAL)
            return try {
                val json = JSONObject(text)
                val list = json.getJSONArray("momentos")
                DayCycle(json.getBoolean("activo"), USUAL.mapIndexed { i, usual ->
                    val saved = list.getJSONObject(i)
                    usual.copy(start = saved.getInt("desde").coerceIn(0, 1439), world = World.fromFile(saved.getString("paleta")))
                })
            } catch (_: JSONException) { DayCycle(false, USUAL) }
        }

        /** Pone la paleta que toca ahora. Devuelve true si cambió. */
        fun apply(context: Context): Boolean {
            val cycle = load(context)
            val prefs = Prefs(context)
            if (!cycle.on) return false
            val world = cycle.moments[cycle.now()].world
            if (world == prefs.world) return false
            prefs.world = world
            return true
        }

        /** Se eligió una paleta a mano: con las paletas según la hora prendidas, queda para el momento de ahora. Devuelve su nombre. */
        fun picked(context: Context, world: World): String? {
            val cycle = load(context)
            val at = cycle.now()
            if (!cycle.on || cycle.moments[at].world == world) return null
            cycle.with(at, cycle.moments[at].copy(world = world)).save(context)
            return cycle.moments[at].name
        }
    }
}

/** Panel para prender las paletas según la hora y elegir la de cada momento. */
object DayCycleSheet {
    fun show(activity: Activity, changed: () -> Unit) {
        fun dp(value: Int) = Ui.dp(activity, value)
        Ui.sheet(activity, "Paletas según la hora", 0.7f, dim = false) { _, box ->
            val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            var cycle = DayCycle.load(activity)
            fun paint() {
                rows.removeAllViews()
                rows.alpha = if (cycle.on) 1f else 0.5f
                cycle.moments.forEachIndexed { i, moment ->
                    fun set(new: DayCycle.Moment) {
                        cycle = cycle.with(i, new)
                        cycle.save(activity)
                        if (DayCycle.apply(activity)) changed()
                        paint()
                    }
                    val choose = { pick(activity, moment) { set(moment.copy(world = it)) } }
                    rows.addView(LinearLayout(activity).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        addView(WorldThumb(context, moment.world).apply { chosen = cycle.on && i == cycle.now() }, LinearLayout.LayoutParams(dp(84), dp(58)))
                        addView(LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(Ui.text(context, moment.name + if (cycle.on && i == cycle.now()) ", ahora" else "", 16f, bold = true))
                            addView(Ui.text(context, moment.world.title, 12f, Ui.MUTED))
                        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
                        addView(Ui.text(context, "desde ${clock(moment.start)}", 14f).apply {
                            gravity = Gravity.CENTER
                            minHeight = dp(44)
                            setPadding(dp(14), 0, dp(14), 0)
                            background = Ui.pressable(Ui.FIELD, dp(22).toFloat())
                            contentDescription = "Hora de ${moment.name}"
                            setOnClickListener {
                                TimePickerDialog(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m -> set(moment.copy(start = h * 60 + m)) },
                                    moment.start / 60, moment.start % 60, DateFormat.is24HourFormat(activity)).show()
                            }
                        })
                        contentDescription = "Paleta de ${moment.name}"
                        setOnClickListener { choose() }
                    }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
                }
            }
            box.addView(Switch(activity).skin().apply {
                text = "Cambiar la paleta sola"
                Ui.lead(this, text)
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = dp(50)
                isChecked = cycle.on
                setOnCheckedChangeListener { _, on ->
                    cycle = cycle.copy(on = on)
                    cycle.save(activity)
                    if (DayCycle.apply(activity)) changed()
                    paint()
                }
            }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            paint()
            box.addView(rows, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            box.addView(Ui.text(activity, "Tocá un momento para elegir su paleta. Los colores de los íconos se guardan aparte para cada una.", 13f, Ui.MUTED),
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(14) })
        }
    }

    private fun clock(minute: Int) = "%d:%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)

    private fun pick(activity: Activity, moment: DayCycle.Moment, done: (World) -> Unit) = Ui.sheet(activity, moment.name, 0.6f, dim = true) { dialog, box ->
        World.entries.chunked(3).forEach { group ->
            val row = LinearLayout(activity)
            group.forEach { world ->
                row.addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(context, 4), 0, Ui.dp(context, 4), Ui.dp(context, 12))
                    contentDescription = world.title
                    addView(WorldThumb(context, world).apply { chosen = world == moment.world }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(context, 76)))
                    addView(Ui.text(context, world.title, 11f).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, Ui.dp(context, 4), 0, 0) })
                    setOnClickListener { dialog.dismiss(); done(world) }
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            }
            repeat(3 - group.size) { row.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f)) }
            box.addView(row)
        }
    }
}
