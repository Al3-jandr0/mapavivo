package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** Tipos de lugar importante, con su color e ícono, como los puntos del radar de GTA. */
enum class PlaceKind(val title: String, val glyph: Int, private val usual: Int) {
    CASA("Casa", R.drawable.g_house, 0xFF9CF59C.toInt()),
    AMIGOS("Casa de amigos", R.drawable.g_friends, 0xFF6FE3F0.toInt()),
    FAMILIA("Familia", R.drawable.g_heart, 0xFFFF8FC4.toInt()),
    TRABAJO("Trabajo", R.drawable.g_briefcase, 0xFFFFC46B.toInt()),
    ESTUDIO("Estudio", R.drawable.g_school, 0xFFA3AEFF.toInt()),
    GIMNASIO("Gimnasio", R.drawable.g_dumbbell, 0xFFFF8A80.toInt()),
    COMIDA("Comida", R.drawable.g_silverware, 0xFFFFA95C.toInt()),
    CAFE("Café", R.drawable.g_coffee, 0xFFE0B083.toInt()),
    COMPRAS("Compras", R.drawable.g_basket, 0xFF86E3A8.toInt()),
    JUEGOS("Juegos", R.drawable.g_gamepad, 0xFFBFA6FF.toInt()),
    TRANSPORTE("Transporte", R.drawable.g_train, 0xFFC3D0DE.toInt()),
    INTERES("Otro", R.drawable.g_star, 0xFFFFE066.toInt()),
    ;

    val color get() = Skin.tone(Skin.world, usual)

    companion object {
        fun fromName(name: String?): PlaceKind = entries.firstOrNull { it.name == name } ?: INTERES
    }
}

/** Un lugar importante para vos: tu casa, la de un amigo, el trabajo. Lo que hay que hacer va en [Mission]. */
data class Place(val id: Long, val name: String, val lat: Double, val lon: Double, val kind: PlaceKind) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("la", lat).put("lo", lon).put("k", kind.name)

    companion object {
        fun fromJson(o: JSONObject) =
            Place(o.getLong("id"), o.getString("n"), o.getDouble("la"), o.getDouble("lo"), PlaceKind.fromName(o.optString("k")))
    }
}

/** Lista guardada en los ajustes de la app como JSON; cada cambio actualiza [revKey] para avisarle al mapa. */
abstract class JsonStore<T>(private val key: String, private val revKey: String) {
    protected abstract fun read(o: JSONObject): T
    protected abstract fun write(item: T): JSONObject
    protected abstract fun id(item: T): Long

    fun all(context: Context): List<T> {
        val raw = Prefs(context).sp.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { read(arr.getJSONObject(it)) }
        } catch (_: org.json.JSONException) {
            emptyList()
        }
    }

    /** Agrega o reemplaza por id. Devuelve false si ya hay demasiados. */
    fun put(context: Context, item: T): Boolean {
        val list = all(context)
        val at = list.indexOfFirst { id(it) == id(item) }
        val kept = if (at < 0 && list.size >= MAX) makeRoom(list) ?: return false else list
        save(context, if (at < 0) kept + item else list.toMutableList().also { it[at] = item })
        return true
    }

    /** La lista llena, sin algo que ya no haga falta; null si no se puede sacar nada. */
    protected open fun makeRoom(list: List<T>): List<T>? = null

    fun remove(context: Context, id: Long) = save(context, all(context).filter { id(it) != id })

    fun save(context: Context, list: List<T>) {
        val arr = JSONArray()
        list.forEach { arr.put(write(it)) }
        // Un solo guardado: así el fondo se entera del cambio con los datos ya escritos.
        Prefs(context).sp.edit().putString(key, arr.toString()).putLong(revKey, System.nanoTime()).apply()
    }

    private companion object { const val MAX = 300 }
}

object PlaceStore : JsonStore<Place>(Prefs.KEY_PLACES, Prefs.KEY_PLACES_REV) {
    override fun read(o: JSONObject) = Place.fromJson(o)
    override fun write(item: Place) = item.toJson()
    override fun id(item: Place) = item.id

    /** Borra el lugar. Sus misiones siguen: se quedan con el punto. */
    fun drop(context: Context, place: Place) {
        MissionStore.save(context, MissionStore.all(context).map { if (it.placeId == place.id) it.copy(placeId = null, lat = place.lat, lon = place.lon) else it })
        HabitStore.save(context, HabitStore.all(context).map { if (it.placeId == place.id) it.copy(placeId = null, lat = place.lat, lon = place.lon) else it })
        remove(context, place.id)
    }
}

/** Panel para nombrar un lugar nuevo y elegir su tipo, o cambiar los de uno guardado ([old]). */
object PlaceSheet {
    fun show(activity: Activity, lat: Double, lon: Double, suggested: String = "", old: Place? = null, onSaved: (Place) -> Unit) {
        val kinds = PlaceKind.entries
        var kind = old?.kind ?: kinds.first()
        Ui.sheet(activity, if (old == null) "Nuevo lugar importante" else "Editar lugar", 0.7f, dim = true) { dialog, box ->
            fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, top) }
            val name = Ui.field(activity, "Nombre (ej. Casa de Juan)")
            name.setText(old?.name ?: suggested)
            box.addView(name, gap(0))
            box.addView(Ui.text(activity, "Tipo", 13f, Ui.MUTED), gap(16))
            box.addView(Ui.chips(activity, kinds.map { Icons.label(activity, it, it.title) }, kind.ordinal) { kind = kinds[it] }, gap(8))
            box.addView(Ui.wideButton(activity, "Guardar lugar", Ui.PINK, Ui.DARK) {
                val title = name.text.toString().trim().ifEmpty { kind.title }.take(40)
                val place = Place(old?.id ?: System.currentTimeMillis(), title, lat, lon, kind)
                if (PlaceStore.put(activity, place)) {
                    dialog.dismiss()
                    onSaved(place)
                } else {
                    Toast.makeText(activity, "Llegaste al máximo de lugares.", Toast.LENGTH_LONG).show()
                }
            }, gap(20))
        }
    }
}
