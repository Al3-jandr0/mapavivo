package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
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

/** Panel para nombrar un lugar nuevo, elegir su tipo, su prioridad y, si querés, un objetivo. */
object PlaceSheet {
    private fun field(activity: Activity, label: String) = EditText(activity).apply {
        hint = label
        setSingleLine()
        setTextColor(Color.WHITE)
        setHintTextColor(Ui.MUTED)
        background = Ui.rounded(Ui.FIELD, Ui.dp(activity, 14).toFloat())
        val pad = Ui.dp(activity, 14)
        setPadding(pad, pad, pad, pad)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }

    /** Fila de opciones en forma de píldora; llama a [picked] con la posición elegida. */
    private fun chips(activity: Activity, labels: List<String>, picked: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(activity)
        val radius = Ui.dp(activity, 20).toFloat()
        val views = mutableListOf<TextView>()
        fun paint(selected: Int) = views.forEachIndexed { i, chip ->
            chip.isSelected = i == selected
            chip.background = Ui.pressable(if (i == selected) Ui.LIGHT else Ui.FIELD, radius)
            chip.setTextColor(if (i == selected) Ui.DARK else Color.WHITE)
        }
        labels.forEachIndexed { i, label ->
            val chip = Ui.text(activity, label, 14f).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(activity, 44)
                setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
                setOnClickListener { paint(i); picked(i) }
            }
            views += chip
            row.addView(chip, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { marginEnd = Ui.dp(activity, 8) })
        }
        paint(0)
        return row
    }

    fun show(activity: Activity, lat: Double, lon: Double, onSaved: (Place) -> Unit) {
        val kinds = PlaceKind.entries
        var kind = kinds.first()
        var priority = 1
        Ui.sheet(activity, "Nuevo lugar", 0.7f, dim = true) { dialog, box ->
            fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, top) }
            val name = field(activity, "Nombre (ej. Casa de Juan)")
            val note = field(activity, "Objetivo opcional (ej. Comprar café)")
            box.addView(name, gap(0))
            box.addView(note, gap(10))
            box.addView(Ui.text(activity, "Tipo", 13f, Ui.MUTED), gap(16))
            box.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(chips(activity, kinds.map { "${it.icon}  ${it.title}" }) { kind = kinds[it] })
            }, gap(8))
            box.addView(Ui.text(activity, "Prioridad", 13f, Ui.MUTED), gap(16))
            box.addView(chips(activity, listOf("♥", "♥♥", "♥♥♥")) { priority = it + 1 }, gap(8))
            box.addView(Ui.wideButton(activity, "Guardar lugar", Ui.PINK, Ui.DARK) {
                val title = name.text.toString().trim().ifEmpty { kind.title }.take(40)
                val place = Place(System.currentTimeMillis(), title, lat, lon, kind, note.text.toString().trim().take(60), priority)
                if (PlaceStore.add(activity, place)) {
                    dialog.dismiss()
                    onSaved(place)
                } else {
                    Toast.makeText(activity, "Llegaste al máximo de lugares.", Toast.LENGTH_LONG).show()
                }
            }, gap(20))
        }
    }
}
