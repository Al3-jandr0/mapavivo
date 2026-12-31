package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** Tipos de lugar importante, con su color e ícono, como los puntos del radar de GTA. */
enum class PlaceKind(val title: String, val icon: String, val color: Int) {
    CASA("Casa", "🏠", 0xFF3D9BE9.toInt()),
    AMIGOS("Casa de amigos", "👥", 0xFF2FB8C9.toInt()),
    FAMILIA("Familia", "💞", 0xFFE0569B.toInt()),
    TRABAJO("Trabajo", "💼", 0xFFE9A23D.toInt()),
    ESTUDIO("Estudio", "🎓", 0xFF5C6BC0.toInt()),
    GIMNASIO("Gimnasio", "💪", 0xFFE2483D.toInt()),
    COMIDA("Comida", "🍔", 0xFFEF8A2B.toInt()),
    CAFE("Café", "☕", 0xFF8B5E3C.toInt()),
    COMPRAS("Compras", "🛒", 0xFF3DB26B.toInt()),
    JUEGOS("Juegos", "🎮", 0xFF7B5CE0.toInt()),
    TRANSPORTE("Transporte", "🚉", 0xFF5C6B7A.toInt()),
    INTERES("Otro", "⭐", 0xFFE8C21F.toInt()),
    ;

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
        if (at < 0 && list.size >= MAX) return false
        save(context, if (at < 0) list + item else list.toMutableList().also { it[at] = item })
        return true
    }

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
}

/** Panel para nombrar un lugar nuevo y elegir su tipo. */
object PlaceSheet {
    fun show(activity: Activity, lat: Double, lon: Double, onSaved: (Place) -> Unit) {
        val kinds = PlaceKind.entries
        var kind = kinds.first()
        Ui.sheet(activity, "Nuevo lugar importante", 0.7f, dim = true) { dialog, box ->
            fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, top) }
            val name = Ui.field(activity, "Nombre (ej. Casa de Juan)")
            box.addView(name, gap(0))
            box.addView(Ui.text(activity, "Tipo", 13f, Ui.MUTED), gap(16))
            box.addView(Ui.chips(activity, kinds.map { "${it.icon}  ${it.title}" }, 0) { kind = kinds[it] }, gap(8))
            box.addView(Ui.wideButton(activity, "Guardar lugar", Ui.PINK, Ui.DARK) {
                val title = name.text.toString().trim().ifEmpty { kind.title }.take(40)
                val place = Place(System.currentTimeMillis(), title, lat, lon, kind)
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
