package com.pronectis.mapavivo

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Context
import android.location.Location
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Una tarea pendiente o un plan. Puede tener fecha y puede tener lugar: uno de los importantes
 * ([placeId]) o un punto suelto del mapa ([lat], [lon]). [priority] va de 1 a 3 corazones.
 */
data class Mission(
    val id: Long,
    val title: String,
    val priority: Int = 1,
    val due: LocalDate? = null,
    val placeId: Long? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val done: Boolean = false,
    /** Lo que mejora en la ficha al cumplirla. */
    val stat: Stat = Stat.DEFAULT,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", title).put("p", priority).put("done", done).put("st", stat.name)
        .putOpt("due", due?.toString()).putOpt("place", placeId).putOpt("la", lat).putOpt("lo", lon)

    /** Dónde es, si tiene lugar. */
    fun spot(places: List<Place>): Pair<Double, Double>? =
        placeId?.let { id -> places.firstOrNull { it.id == id }?.let { it.lat to it.lon } }
            ?: if (lat != null && lon != null) lat to lon else null

    companion object {
        /** Corazones de prioridad. La marca final pide el dibujo de texto: sin ella salen como emoji. */
        fun hearts(count: Int) = "♥\uFE0E".repeat(count)

        fun fromJson(o: JSONObject) = Mission(
            id = o.getLong("id"),
            title = o.getString("t"),
            priority = o.optInt("p", 1).coerceIn(1, 3),
            due = if (o.has("due")) LocalDate.parse(o.getString("due")) else null,
            placeId = if (o.has("place")) o.getLong("place") else null,
            lat = if (o.has("la")) o.getDouble("la") else null,
            lon = if (o.has("lo")) o.getDouble("lo") else null,
            done = o.optBoolean("done"),
            stat = Stat.of(o.optString("st")),
        )

        fun dateLabel(date: LocalDate): String = when (date) {
            LocalDate.now() -> "Hoy"
            LocalDate.now().plusDays(1) -> "Mañana"
            else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale("es", "AR")))
        }
    }
}

object MissionStore : JsonStore<Mission>(Prefs.KEY_MISSIONS, Prefs.KEY_MISSIONS_REV) {
    override fun read(o: JSONObject) = Mission.fromJson(o)
    override fun write(item: Mission) = item.toJson()
    override fun id(item: Mission) = item.id

    /** Para una misión nueva con la lista llena se va la cumplida más vieja: lo que pagó sigue en la ficha. */
    override fun makeRoom(list: List<Mission>) = list.firstOrNull { it.done }?.let { list - it }

    fun complete(context: Context, mission: Mission): Gain {
        put(context, mission.copy(done = true))
        return Player(context).earn(mission)
    }

    /** Vuelve a quedar pendiente y devuelve lo que pagó. */
    fun reopen(context: Context, mission: Mission) {
        put(context, mission.copy(done = false))
        Player(context).undoMission(mission.id)
    }

    fun open(context: Context) = all(context).filter { !it.done }

    /** Las que vencen hoy o están atrasadas primero; después las más cercanas y las de mayor prioridad. */
    fun sorted(missions: List<Mission>, places: List<Place>, here: Pair<Double, Double>?): List<Mission> {
        val today = LocalDate.now()
        return missions.sortedWith(
            compareBy(
                { if (it.due != null && it.due <= today) 0 else 1 },
                { m -> meters(here, m.spot(places)) ?: Float.MAX_VALUE },
                { it.due ?: LocalDate.MAX },
                { -it.priority },
            ),
        )
    }

    fun meters(from: Pair<Double, Double>?, to: Pair<Double, Double>?): Float? {
        if (from == null || to == null) return null
        val out = FloatArray(1)
        Location.distanceBetween(from.first, from.second, to.first, to.second, out)
        return out[0]
    }

    /**
     * Hasta la 0.5 cada lugar llevaba su objetivo adentro. Se separan una sola vez: el objetivo pasa a ser
     * una misión en ese lugar, y los que eran solo un destino, trámite, regalo o cita quedan como misión.
     */
    fun migrate(context: Context) {
        val sp = Prefs(context).sp
        if (sp.contains(Prefs.KEY_MISSIONS)) return
        val missions = mutableListOf<Mission>()
        val keep = JSONArray()
        try {
            val old = JSONArray(sp.getString(Prefs.KEY_PLACES, null) ?: "[]")
            for (i in 0 until old.length()) {
                val o = old.getJSONObject(i)
                val goal = o.optString("note")
                val onlyMission = o.optString("k") in setOf("DESTINO", "TRAMITES", "REGALOS", "CITAS")
                val name = o.getString("n")
                if (!onlyMission) keep.put(Place.fromJson(o).toJson())
                if (onlyMission || goal.isNotEmpty()) {
                    val title = if (goal.isEmpty()) name else if (onlyMission) "$goal ($name)" else goal
                    missions += Mission(
                        o.getLong("id"), title, o.optInt("p", 1).coerceIn(1, 3),
                        placeId = if (onlyMission) null else o.getLong("id"),
                        lat = if (onlyMission) o.getDouble("la") else null, lon = if (onlyMission) o.getDouble("lo") else null,
                    )
                }
            }
        } catch (_: org.json.JSONException) {
            return // Datos que no se entienden: mejor no tocarlos.
        }
        val arr = JSONArray()
        missions.forEach { arr.put(it.toJson()) }
        sp.edit().putString(Prefs.KEY_PLACES, keep.toString()).putString(Prefs.KEY_MISSIONS, arr.toString()).apply()
    }
}

/** Panel para crear o editar una misión. */
object MissionSheet {
    /** [saved] recibe la misión ya guardada y si falta marcar su punto en el mapa. */
    fun show(activity: Activity, old: Mission?, saved: (Mission, Boolean) -> Unit) {
        val places = PlaceStore.all(activity)
        var due = old?.due
        var priority = old?.priority ?: 1
        var stat = old?.stat ?: Stat.DEFAULT
        val hadPoint = old?.placeId == null && old?.lat != null

        // Opciones de lugar: ninguno, un punto del mapa, y cada lugar importante.
        val where = listOf<CharSequence>("Sin lugar", if (hadPoint) "Marcar otro punto" else "Marcar en el mapa") +
            (if (hadPoint) listOf("Punto marcado") else emptyList()) + places.map { Icons.label(activity, it) }
        val firstPlace = if (hadPoint) 3 else 2
        val placeAt = places.indexOfFirst { it.id == old?.placeId }
        var spot = if (placeAt >= 0) firstPlace + placeAt else if (hadPoint) 2 else 0

        Ui.sheet(activity, if (old == null) "Nueva misión" else "Editar misión", 0.75f, dim = true) { dialog, box ->
            fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, top) }
            val title = Ui.field(activity, "Qué hay que hacer (ej. Comprar café)")
            old?.let { title.setText(it.title) }
            box.addView(title, gap(0))

            box.addView(Ui.text(activity, "Cuándo", 13f, Ui.MUTED), gap(16))
            val today = LocalDate.now()
            val dates = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            fun paintDates() {
                val known = listOf(null, today, today.plusDays(1))
                val other = due !in known
                dates.removeAllViews()
                dates.addView(Ui.chips(activity, listOf("Sin fecha", "Hoy", "Mañana", if (other) Mission.dateLabel(due!!) else "Otro día…"),
                    if (other) 3 else known.indexOf(due)) { i ->
                    if (i < 3) {
                        due = known[i]
                    } else {
                        val start = due ?: today
                        DatePickerDialog(activity, { _, y, m, d -> due = LocalDate.of(y, m + 1, d); paintDates() },
                            start.year, start.monthValue - 1, start.dayOfMonth).apply {
                            setOnCancelListener { paintDates() }
                        }.show()
                    }
                })
            }
            paintDates()
            box.addView(dates, gap(8))

            box.addView(Ui.text(activity, "Dónde", 13f, Ui.MUTED), gap(16))
            box.addView(Ui.chips(activity, where, spot) { spot = it }, gap(8))

            box.addView(Ui.text(activity, "Prioridad", 13f, Ui.MUTED), gap(16))
            box.addView(Ui.chips(activity, (1..3).map { "${Mission.hearts(it)}  +${Pay.mission(it).respect}" }, priority - 1) { priority = it + 1 }, gap(8))

            box.addView(Ui.text(activity, "Qué mejora en tu ficha", 13f, Ui.MUTED), gap(16))
            val player = Player(activity)
            box.addView(Ui.chips(activity, Stat.entries.map { player.title(it) }, stat.ordinal) { stat = Stat.entries[it] }, gap(8))

            box.addView(Ui.wideButton(activity, "Guardar misión", Ui.PINK, Ui.DARK) {
                val text = title.text.toString().trim().take(60)
                if (text.isEmpty()) {
                    title.error = "Escribí qué hay que hacer"
                    return@wideButton
                }
                val keepPoint = hadPoint && spot == 2
                val mission = Mission(
                    old?.id ?: System.currentTimeMillis(), text, priority, due,
                    placeId = places.getOrNull(spot - firstPlace)?.id,
                    lat = if (keepPoint) old?.lat else null, lon = if (keepPoint) old?.lon else null,
                    done = old?.done ?: false, stat = stat,
                )
                if (MissionStore.put(activity, mission)) {
                    dialog.dismiss()
                    saved(mission, spot == 1)
                } else {
                    Toast.makeText(activity, "Llegaste al máximo de misiones.", Toast.LENGTH_LONG).show()
                }
            }, gap(20))
            if (old != null) box.addView(Ui.wideButton(activity, "Borrar misión", Ui.FIELD, Ui.PINK) {
                MissionStore.remove(activity, old.id)
                dialog.dismiss()
                saved(old, false)
            }, gap(10))
        }
    }
}
