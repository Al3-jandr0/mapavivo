package com.pronectis.mapavivo

import android.content.Context
import android.content.SharedPreferences

/** Ajustes compartidos entre la pantalla de configuración y el fondo de pantalla (mismo proceso). */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.applicationContext.getSharedPreferences("mapa_vivo", Context.MODE_PRIVATE)

    var world: World
        get() = World.fromFile(sp.getString(KEY_WORLD, null))
        set(v) = sp.edit().putString(KEY_WORLD, v.file).apply()

    /** Zoom de MapLibre: 14 = barrio, 16 = cuadras, 17.5 = calles muy de cerca. */
    var zoom: Float
        get() = sp.getFloat(KEY_ZOOM, 15.5f)
        set(v) = sp.edit().putFloat(KEY_ZOOM, v).apply()

    /** Retoques del usuario para un mundo, en JSON; null si está como vino. */
    fun tweaks(world: World): String? = sp.getString(KEY_TWEAKS + world.file, null)

    fun saveTweaks(world: World, json: String?) {
        val edit = sp.edit()
        if (json == null) edit.remove(KEY_TWEAKS + world.file) else edit.putString(KEY_TWEAKS + world.file, json)
        edit.putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()
    }

    var tilt3d: Boolean
        get() = sp.getBoolean(KEY_TILT, false)
        set(v) = sp.edit().putBoolean(KEY_TILT, v).apply()

    /** El mapa se desplaza un poco al pasar entre pantallas de inicio. */
    var parallax: Boolean
        get() = sp.getBoolean(KEY_PARALLAX, true)
        set(v) = sp.edit().putBoolean(KEY_PARALLAX, v).apply()

    /** Dibujar tus lugares anotados sobre el mapa. */
    var showPlaces: Boolean
        get() = sp.getBoolean(KEY_SHOW_PLACES, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_PLACES, v).apply()

    /** Mostrar el aviso del lugar más cercano (objetivo y distancia). */
    var showHud: Boolean
        get() = sp.getBoolean(KEY_SHOW_HUD, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_HUD, v).apply()

    var refreshMinutes: Int
        get() = sp.getInt(KEY_REFRESH, 30)
        set(v) = sp.edit().putInt(KEY_REFRESH, v).apply()

    /** Última ubicación conocida; sirve si no hay permiso o el GPS no responde. */
    fun lastFix(): Pair<Double, Double>? {
        if (!sp.contains(KEY_LAT)) return null
        return java.lang.Double.longBitsToDouble(sp.getLong(KEY_LAT, 0)) to
            java.lang.Double.longBitsToDouble(sp.getLong(KEY_LON, 0))
    }

    fun saveFix(lat: Double, lon: Double) {
        sp.edit()
            .putLong(KEY_LAT, java.lang.Double.doubleToRawLongBits(lat))
            .putLong(KEY_LON, java.lang.Double.doubleToRawLongBits(lon))
            .apply()
    }

    /** Cambia cuando cambia algo que obliga a volver a dibujar el mapa. */
    fun styleKey() = "${world.file}|$zoom|$tilt3d|$parallax|${sp.getLong(KEY_PLACES_REV, 0)}|${sp.getLong(KEY_TWEAKS_REV, 0)}"

    /** La configuración lo incrementa para pedir un redibujado inmediato. */
    fun requestRedraw() = sp.edit().putLong(KEY_NONCE, System.nanoTime()).apply()

    companion object {
        const val KEY_WORLD = "world"
        const val KEY_ZOOM = "zoom"
        const val KEY_TILT = "tilt3d"
        const val KEY_PARALLAX = "parallax"
        const val KEY_REFRESH = "refresh_minutes"
        private const val KEY_TWEAKS = "tweaks_"
        /** Cambia cada vez que se retoca un estilo. */
        const val KEY_TWEAKS_REV = "tweaks_rev"
        const val KEY_NONCE = "redraw_nonce"
        const val KEY_SHOW_PLACES = "show_places"
        const val KEY_SHOW_HUD = "show_hud"
        /** Cambia cada vez que se agrega o borra un lugar. */
        const val KEY_PLACES_REV = "places_rev"
        private const val KEY_LAT = "last_lat"
        private const val KEY_LON = "last_lon"

        /** Ajustes que, al cambiar, piden un mapa nuevo. */
        val RENDER_KEYS = setOf(KEY_WORLD, KEY_ZOOM, KEY_TILT, KEY_PARALLAX, KEY_NONCE, KEY_PLACES_REV, KEY_TWEAKS_REV)

        /** Ajustes que solo piden volver a pintar la imagen que ya hay. */
        val DRAW_KEYS = setOf(KEY_SHOW_PLACES, KEY_SHOW_HUD)

        /** Si nunca hubo ubicación: el Obelisco, Buenos Aires. */
        const val DEFAULT_LAT = -34.6037
        const val DEFAULT_LON = -58.3816
    }
}
