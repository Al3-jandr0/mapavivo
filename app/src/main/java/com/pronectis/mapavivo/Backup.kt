package com.pronectis.mapavivo

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate

/**
 * Copia de seguridad en un archivo: lugares, misiones, entrenamientos, alarmas, la ficha de jugador, lo destapado en el mapa, retoques de estilos y ajustes. No lleva tu última ubicación.
 * Solo se leen claves conocidas y con su tipo, así un archivo dañado no puede dejar la app sin abrir.
 */
class Backup private constructor(private val values: Map<String, Any>, val date: String, val places: Int, val missions: Int, private val training: JSONObject?, private val clock: JSONObject?, private val player: JSONObject?, private val fog: JSONObject?) {

    /** Reemplaza todo lo que hay por lo de la copia. */
    fun restore(context: Context) {
        val sp = Prefs(context).sp
        val edit = sp.edit()
        // Las copias de antes de la 0.26 no traen notas, y las de antes de la 0.32, contactos: quedan los que hay.
        sp.all.keys.filter { typeOf(it) != null && (it != Prefs.KEY_NOTES && it != Prefs.KEY_CONTACTS || it in values) }.forEach { edit.remove(it) }
        for ((key, value) in values) when (value) {
            is Boolean -> edit.putBoolean(key, value)
            is Float -> edit.putFloat(key, value)
            is Set<*> -> edit.putStringSet(key, value.map { it.toString() }.toSet())
            else -> edit.putString(key, value.toString())
        }
        // Sin esta clave se tomaría por una versión vieja y se volverían a separar los lugares.
        if (Prefs.KEY_MISSIONS !in values) edit.putString(Prefs.KEY_MISSIONS, "[]")
        val now = System.nanoTime()
        edit.putLong(Prefs.KEY_PLACES_REV, now).putLong(Prefs.KEY_MISSIONS_REV, now).putLong(Prefs.KEY_TWEAKS_REV, now).apply()
        // Las copias de antes de la 0.12 no traen entrenamientos: en ese caso quedan los que hay.
        training?.let { Workouts(context).restore(it) }
        clock?.let { Clocks.restore(context, it) }
        // Una copia de antes de la 0.16 no trae ficha: queda la que hay, y se suma lo entrenado que venga en la copia.
        player?.let { Player(context).restore(it) }
        // Las de antes de la 0.28 no traen lo destapado: queda lo que hay.
        fog?.let { Fog.restore(context, it) }
        Player(context).count(Workouts(context))
        AppIcons.migrate(context)
    }

    private enum class Kind { FLAG, NUMBER, TEXT, SET }

    companion object {
        private const val APP = "mapa-vivo"
        private const val VERSION = 1
        const val MAX_BYTES = 20_000_000

        fun fileName() = "mapa-vivo-copia-${LocalDate.now()}.json"

        private fun typeOf(key: String): Kind? = when (key) {
            Prefs.KEY_TILT, Prefs.KEY_PARALLAX, Prefs.KEY_SHOW_PLACES, Prefs.KEY_SHOW_HUD, Prefs.KEY_SHOP_NAMES,
            Prefs.KEY_CLOCK, Prefs.KEY_TOOLS_TOP, Prefs.KEY_TOOLS_FOLD, Prefs.KEY_CLOCK_WEEK, Prefs.KEY_WALL_BUS, Prefs.KEY_SUBTE, Prefs.KEY_FOG, Prefs.KEY_WEATHER, Prefs.KEY_WEATHER_CLOCK, Prefs.KEY_WEATHER_MAP, Prefs.KEY_SOUNDS, Prefs.KEY_SOUND_TAPS, Prefs.KEY_ICONS_LIST -> Kind.FLAG
            Prefs.KEY_ZOOM, Prefs.KEY_BEARING, Prefs.KEY_APPS_SIZE, Prefs.KEY_TOOLS_SIZE, Prefs.KEY_TILT_AMOUNT, Prefs.KEY_FOG_DENSITY, Prefs.KEY_WEATHER_FORCE, Prefs.KEY_SOUND_VOLUME, Prefs.KEY_CLOCK_SIZE, Prefs.KEY_CLOCK_PLACE -> Kind.NUMBER
            Prefs.KEY_WORLD, Prefs.KEY_MOTION, Prefs.KEY_PLACES, Prefs.KEY_MISSIONS, Prefs.KEY_HABITS, Prefs.KEY_NOTES, Prefs.KEY_CONTACTS, Prefs.KEY_SIDE_APPS,
            Prefs.KEY_SOUND_SET, Prefs.KEY_APP_ICONS, Prefs.KEY_ICON_STYLE, Prefs.KEY_ICON_BACK, Prefs.KEY_ICON_INK, Prefs.KEY_CYCLE, Prefs.KEY_SHOP_REACH, Prefs.KEY_APPS_LAYOUT, Prefs.KEY_DRAWER, Prefs.KEY_APP_GROUPS, Prefs.KEY_CLOCK_STYLE, Prefs.KEY_CLOCK_SIDE -> Kind.TEXT
            Prefs.KEY_SHOPS_OFF -> Kind.SET
            else -> if (World.entries.any { key == Prefs.KEY_TWEAKS + it.file || key == Prefs.KEY_ICON_STYLE + "_" + it.file || key == Prefs.KEY_ICON_PACK + "_" + it.file || key == Prefs.KEY_ICON_BACK + "_" + it.file || key == Prefs.KEY_ICON_INK + "_" + it.file ||
                ClockPart.entries.any { part -> key == part.key(it) } }) Kind.TEXT else null
        }

        fun export(context: Context): String {
            val data = JSONObject()
            Prefs(context).sp.all.forEach { (key, value) ->
                if (typeOf(key) != null) data.put(key, if (value is Set<*>) JSONArray(value) else value)
            }
            return JSONObject().put("app", APP).put("version", VERSION).put("fecha", LocalDate.now().toString()).put("datos", data)
                .put("entrenar", Workouts(context).export()).put("reloj", Clocks.export(context)).put("ficha", Player(context).export()).put("niebla", Fog.export(context)).toString(1)
        }

        /** Lee una copia sin aplicarla; null si el archivo no es una copia sana. */
        fun read(text: String): Backup? = try {
            val root = JSONObject(text)
            require(root.getString("app") == APP && root.getInt("version") <= VERSION)
            val data = root.getJSONObject("datos")
            val values = HashMap<String, Any>()
            for (key in data.keys()) when (typeOf(key)) {
                Kind.FLAG -> values[key] = data.getBoolean(key)
                Kind.NUMBER -> values[key] = data.getDouble(key).toFloat().also { require(it.isFinite()) }
                Kind.TEXT -> values[key] = data.getString(key)
                Kind.SET -> values[key] = data.getJSONArray(key).let { list -> (0 until list.length()).map { list.getString(it) }.toSet() }
                null -> Unit
            }
            fun <T> list(key: String, read: (JSONObject) -> T) =
                JSONArray(values[key] as String? ?: "[]").let { all -> (0 until all.length()).map { read(all.getJSONObject(it)) } }
            values.filterKeys { it.startsWith(Prefs.KEY_TWEAKS) }.values.forEach { JSONObject(it as String) }
            list(Prefs.KEY_HABITS, Habit::fromJson)
            list(Prefs.KEY_NOTES, Note::fromJson)
            list(Prefs.KEY_CONTACTS, Contact::fromJson)
            val training = root.optJSONObject("entrenar")?.also(Workouts::check)
            val clock = root.optJSONObject("reloj")?.also(Clocks::check)
            Backup(values, root.optString("fecha"), list(Prefs.KEY_PLACES, Place::fromJson).size, list(Prefs.KEY_MISSIONS, Mission::fromJson).size, training, clock, root.optJSONObject("ficha")?.also(Player::check), root.optJSONObject("niebla")?.also(Fog::check))
        } catch (_: JSONException) { null } catch (_: RuntimeException) { null }
    }
}
