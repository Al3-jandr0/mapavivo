package com.pronectis.mapavivo

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Qué es para vos. Define el dibujo y el color de su casa en el mapa. */
enum class Bond(val title: String, val place: PlaceKind) { AMIGO("Amistad", PlaceKind.AMIGOS), FAMILIA("Familia", PlaceKind.FAMILIA), TRABAJO("Trabajo", PlaceKind.TRABAJO), OTRO("Conocido", PlaceKind.INTERES) }

/** Un contacto de la miniapp. Su casa es un [Place] común, así sirve también para misiones y para llegar. Queda en el teléfono. */
data class Contact(val id: Long, val name: String, val phone: String = "", val bond: Bond = Bond.AMIGO, val note: String = "", val placeId: Long? = null) {
    val initials get() = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.let { words -> if (words.size > 1) listOf(words.first(), words.last()) else words }
        .joinToString("") { String(Character.toChars(it.codePointAt(0))) }.uppercase()

    fun matches(query: String) = query.isEmpty() || query in App.plain("$name\n$note") || digits(query).let { it.length > 2 && it in digits(phone) }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("t", phone).put("g", bond.name).put("x", note).putOpt("casa", placeId)

    companion object {
        const val NAME = 40
        fun digits(text: String) = text.filter { it in '0'..'9' }
        fun fromJson(o: JSONObject) = Contact(o.getLong("id"), o.getString("n").take(NAME), o.optString("t").take(30), Bond.entries.firstOrNull { it.name == o.optString("g") } ?: Bond.OTRO,
            o.optString("x").take(300), if (o.has("casa")) o.getLong("casa") else null)
        fun sorted(list: List<Contact>) = list.sortedBy { App.plain(it.name) }
    }
}

object ContactStore {
    fun all(context: Context): List<Contact> = try {
        val list = JSONArray(Prefs(context).sp.getString(Prefs.KEY_CONTACTS, null) ?: "[]")
        (0 until list.length()).map { Contact.fromJson(list.getJSONObject(it)) }
    } catch (_: JSONException) { emptyList() }

    fun find(context: Context, id: Long) = all(context).firstOrNull { it.id == id }
    fun at(context: Context, place: Place) = all(context).firstOrNull { it.placeId == place.id }
    fun home(context: Context, contact: Contact): Place? = contact.placeId?.let { id -> PlaceStore.all(context).firstOrNull { it.id == id } }

    /** Guarda los cambios. La casa que se marcó desde acá lleva el nombre del contacto: lo sigue si cambia. */
    fun save(context: Context, contact: Contact) {
        val before = find(context, contact.id)
        write(context, all(context).filter { it.id != contact.id } + contact)
        val home = home(context, contact) ?: return
        if (before != null && home.name == before.name && home.kind == before.bond.place) PlaceStore.put(context, home.copy(name = contact.name, kind = contact.bond.place))
    }

    /** Marca la casa en un punto; si ya tenía una, la mueve. Devuelve false si no entran más lugares. */
    fun settle(context: Context, contact: Contact, lat: Double, lon: Double): Boolean {
        val old = home(context, contact)
        val place = old?.copy(lat = lat, lon = lon) ?: Place(System.currentTimeMillis(), contact.name, lat, lon, contact.bond.place)
        if (!PlaceStore.put(context, place)) return false
        save(context, contact.copy(placeId = place.id))
        return true
    }

    /** ¿La casa nació de este contacto? Un lugar que ya estaba guardado se deja donde está. */
    fun owns(contact: Contact, home: Place) = home.name == contact.name

    fun delete(context: Context, contact: Contact) {
        home(context, contact)?.takeIf { owns(contact, it) }?.let { PlaceStore.drop(context, it) }
        write(context, all(context).filter { it.id != contact.id })
    }

    private fun write(context: Context, list: List<Contact>) =
        Prefs(context).sp.edit().putString(Prefs.KEY_CONTACTS, JSONArray(list.map { it.toJson() }).toString()).apply()
}
