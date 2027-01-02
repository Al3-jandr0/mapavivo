package com.pronectis.mapavivo

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Un renglón de una lista. */
data class NoteItem(val text: String, val done: Boolean = false)

/** Una nota: texto corrido o, con [items], una lista para tildar. [changed]: cuándo se tocó por última vez. */
data class Note(
    val id: Long, val title: String = "", val text: String = "", val items: List<NoteItem>? = null,
    val tone: IconTone? = null, val pinned: Boolean = false, val changed: Long = 0,
) {
    val isEmpty get() = title.isBlank() && text.isBlank() && items.orEmpty().all { it.text.isBlank() }

    /** Cada renglón del texto pasa a ser uno de la lista. */
    fun asList() = if (items != null) this else copy(text = "", items = text.lines().filter { it.isNotBlank() }.map { NoteItem(it.trim()) })
    fun asText() = if (items == null) this else copy(text = items.filter { it.text.isNotBlank() }.joinToString("\n") { it.text }, items = null)

    /** Para mandarla a otra app. */
    fun share() = listOf(title, items?.filter { it.text.isNotBlank() }?.joinToString("\n") { (if (it.done) "☑ " else "☐ ") + it.text } ?: text).filter { it.isNotBlank() }.joinToString("\n\n")

    /** El nombre de la misión que sale de esta nota. */
    fun headline() = title.ifBlank { (items?.firstOrNull { it.text.isNotBlank() }?.text ?: text.trim().lineSequence().firstOrNull().orEmpty()) }.trim().take(80)

    fun matches(query: String) = query.isEmpty() || query in App.plain(title + "\n" + text + "\n" + items.orEmpty().joinToString("\n") { it.text })

    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", title).put("x", text).put("fija", pinned).put("v", changed).putOpt("c", tone?.name)
        .putOpt("i", items?.let { list -> JSONArray(list.map { JSONObject().put("t", it.text).put("ok", it.done) }) })

    companion object {
        fun fromJson(o: JSONObject) = Note(
            o.getLong("id"), o.optString("t"), o.optString("x"),
            o.optJSONArray("i")?.let { list -> (0 until list.length()).map { i -> list.getJSONObject(i).let { NoteItem(it.optString("t"), it.optBoolean("ok")) } } },
            IconTone.of(o.optString("c")), o.optBoolean("fija"), o.optLong("v"),
        )

        /** Primero las fijas y después las últimas que se tocaron. */
        fun sorted(notes: List<Note>) = notes.sortedWith(compareBy({ !it.pinned }, { -it.changed }))
    }
}

object NoteStore {
    fun all(context: Context): List<Note> = try {
        val list = JSONArray(Prefs(context).sp.getString(Prefs.KEY_NOTES, null) ?: "[]")
        (0 until list.length()).map { Note.fromJson(list.getJSONObject(it)) }
    } catch (_: JSONException) { emptyList() }

    fun find(context: Context, id: Long) = all(context).firstOrNull { it.id == id }

    /** Una nota vacía no se guarda; si antes tenía algo, se borra. */
    fun save(context: Context, note: Note) = write(context, all(context).filter { it.id != note.id } + if (note.isEmpty) emptyList() else listOf(note))

    fun delete(context: Context, id: Long) = write(context, all(context).filter { it.id != id })

    private fun write(context: Context, notes: List<Note>) =
        Prefs(context).sp.edit().putString(Prefs.KEY_NOTES, JSONArray(notes.map { it.toJson() }).toString()).apply()
}
