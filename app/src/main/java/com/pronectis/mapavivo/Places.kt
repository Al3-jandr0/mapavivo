package com.pronectis.mapavivo

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import org.json.JSONArray
import org.json.JSONObject

/** Tipos de lugar: cada uno es un "blip" con su color e ícono, como en el radar de GTA. */
enum class PlaceKind(val title: String, val icon: String, val color: Int) {
    DESTINO("Destino / misión", "📍", 0xFFC24BE0.toInt()),
    CASA("Casa", "🏠", 0xFF3D9BE9.toInt()),
    TRABAJO("Trabajo", "💼", 0xFFE9A23D.toInt()),
    GIMNASIO("Gimnasio", "💪", 0xFFE2483D.toInt()),
    COMIDA("Comida", "🍔", 0xFFEF8A2B.toInt()),
    CAFE("Café", "☕", 0xFF8B5E3C.toInt()),
    COMPRAS("Compras", "🛒", 0xFF3DB26B.toInt()),
    AMIGOS("Amigos", "👥", 0xFF2FB8C9.toInt()),
    JUEGOS("Juegos", "🎮", 0xFF7B5CE0.toInt()),
    TRANSPORTE("Transporte", "🚉", 0xFF5C6B7A.toInt()),
    INTERES("De interés", "⭐", 0xFFE8C21F.toInt()),
    TRAMITES("Trámites", "💲", 0xFF4FA36B.toInt()),
    REGALOS("Regalos", "🎁", 0xFFE0569B.toInt()),
    CITAS("Citas", "💕", 0xFFFF5EA8.toInt()),
    ;

    companion object {
        fun fromName(name: String?): PlaceKind = entries.firstOrNull { it.name == name } ?: INTERES
    }
}

/** Un lugar anotado por vos. [note] es el "objetivo" opcional (ej. "Comprar café"); [priority] va de 1 a 3 corazones. */
data class Place(
    val id: Long,
    val name: String,
    val lat: Double,
    val lon: Double,
    val kind: PlaceKind,
    val note: String = "",
    val priority: Int = 1,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("n", name).put("la", lat).put("lo", lon)
        .put("k", kind.name).put("note", note).put("p", priority)

    companion object {
        fun fromJson(o: JSONObject) = Place(
            id = o.getLong("id"),
            name = o.getString("n"),
            lat = o.getDouble("la"),
            lon = o.getDouble("lo"),
            kind = PlaceKind.fromName(o.optString("k")),
            note = o.optString("note", ""),
            priority = o.optInt("p", 1).coerceIn(1, 3),
        )
    }
}

/** Guarda los lugares en los ajustes de la app (JSON). Cada cambio pide un mapa nuevo al fondo. */
object PlaceStore {
    private const val KEY = "places_json"
    const val MAX_PLACES = 200

    fun all(context: Context): List<Place> {
        val raw = Prefs(context).sp.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Place.fromJson(arr.getJSONObject(it)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Devuelve false si ya hay demasiados lugares. */
    fun add(context: Context, place: Place): Boolean {
        val list = all(context)
        if (list.size >= MAX_PLACES) return false
        save(context, list + place)
        return true
    }

    fun remove(context: Context, id: Long) = save(context, all(context).filter { it.id != id })

    private fun save(context: Context, list: List<Place>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        // Un solo guardado: así el fondo se entera del cambio con los datos ya escritos.
        Prefs(context).sp.edit()
            .putString(KEY, arr.toString())
            .putLong(Prefs.KEY_PLACES_REV, System.nanoTime())
            .apply()
    }
}

/** Ventana para nombrar un lugar nuevo, elegir su tipo y, si querés, ponerle un objetivo. */
object PlaceDialog {
    fun show(activity: Activity, lat: Double, lon: Double, onSaved: (Place) -> Unit) {
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val kinds = PlaceKind.entries

        val name = EditText(activity).apply {
            hint = "Nombre (ej. Casa de Juan)"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val note = EditText(activity).apply {
            hint = "Objetivo opcional (ej. Comprar café)"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val spinner = Spinner(activity).apply {
            adapter = ArrayAdapter(
                activity, android.R.layout.simple_spinner_dropdown_item,
                kinds.map { "${it.icon}  ${it.title}" },
            )
        }
        val priority = Spinner(activity).apply {
            adapter = ArrayAdapter(
                activity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Prioridad: ♥", "Prioridad: ♥♥", "Prioridad: ♥♥♥"),
            )
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(name)
            addView(note)
            addView(spinner)
            addView(priority)
        }

        AlertDialog.Builder(activity)
            .setTitle("Nuevo lugar")
            .setView(box)
            .setPositiveButton("Guardar") { _, _ ->
                val kind = kinds[spinner.selectedItemPosition]
                val title = name.text.toString().trim().ifEmpty { kind.title }.take(40)
                val place = Place(System.currentTimeMillis(), title, lat, lon, kind, note.text.toString().trim().take(60), priority.selectedItemPosition + 1)
                if (PlaceStore.add(activity, place)) onSaved(place)
                else android.widget.Toast.makeText(activity, "Llegaste al máximo de lugares.", android.widget.Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
