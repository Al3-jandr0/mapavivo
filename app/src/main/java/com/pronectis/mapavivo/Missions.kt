package com.pronectis.mapavivo

import android.content.Context
import android.location.Location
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
    /** La rutina de la que sale; esas no se guardan en [MissionStore]. */
    val routine: Long? = null,
    /** La historia y el capítulo que se completan al cumplirla. */
    val story: Long? = null,
    val chapter: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", title).put("p", priority).put("done", done).put("st", stat.name)
        .putOpt("due", due?.toString()).putOpt("place", placeId).putOpt("la", lat).putOpt("lo", lon)
        .apply { if (story != null) put("hi", story).put("ca", chapter) }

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
            story = if (o.has("hi")) o.getLong("hi") else null,
            chapter = o.optInt("ca"),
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

    fun byId(context: Context, id: Long) = all(context).firstOrNull { it.id == id }

    fun complete(context: Context, mission: Mission): Gain {
        if (mission.routine != null) HabitStore.mark(context, mission, done = true) else put(context, mission.copy(done = true))
        return Player(context).earn(mission)
    }

    /** Vuelve a quedar pendiente y devuelve lo que pagó. */
    fun reopen(context: Context, mission: Mission) {
        if (mission.routine != null) HabitStore.mark(context, mission, done = false) else put(context, mission.copy(done = false))
        Player(context).undoMission(mission.id)
    }

    /** Lo pendiente, con lo que toca de cada rutina. */
    fun open(context: Context) = all(context).filter { !it.done } + HabitStore.open(context)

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
