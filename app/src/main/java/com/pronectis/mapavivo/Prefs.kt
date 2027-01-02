package com.pronectis.mapavivo

import android.content.Context
import android.content.SharedPreferences

/** Movimiento del mapa del fondo. */
enum class Motion(val title: String) {
    /** El norte queda arriba y el mapa se mece un poco cuando movés el celular. */
    SUAVE("Suave"),
    QUIETO("Quieto"),
}

/** Ajustes compartidos entre la pantalla de configuración y el fondo de pantalla (mismo proceso). */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.applicationContext.getSharedPreferences("mapa_vivo", Context.MODE_PRIVATE)

    var world: World
        get() = World.fromFile(sp.getString(KEY_WORLD, null))
        set(v) = sp.edit().putString(KEY_WORLD, v.file).apply()

    /** Zoom de MapLibre: 14 = barrio, 16 = cuadras, 17.5 = calles muy de cerca. */
    var zoom: Float
        get() = sp.getFloat(KEY_ZOOM, 15.5f).coerceIn(12f, 18f)
        set(v) = sp.edit().putFloat(KEY_ZOOM, v).apply()

    /** Retoques del usuario para un mundo, en JSON; null si está como vino. */
    fun tweaks(world: World): String? = sp.getString(KEY_TWEAKS + world.file, null)

    fun saveTweaks(world: World, json: String?) {
        val edit = sp.edit()
        if (json == null) edit.remove(KEY_TWEAKS + world.file) else edit.putString(KEY_TWEAKS + world.file, json)
        edit.putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()
    }

    /** Tipos de negocio cuyo ícono se muestra en el mapa. */
    fun shopGroups(): List<ShopGroup> {
        val off = sp.getStringSet(KEY_SHOPS_OFF, null).orEmpty()
        return ShopGroup.entries.filter { it.name !in off }
    }

    fun showShops(group: ShopGroup, on: Boolean) {
        val off = sp.getStringSet(KEY_SHOPS_OFF, null).orEmpty()
        sp.edit().putStringSet(KEY_SHOPS_OFF, if (on) off - group.name else off + group.name)
            .putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()
    }

    /** Nombre debajo de cada negocio, de cerca. Apagado quedan solo los íconos. */
    var shopNames: Boolean
        get() = sp.getBoolean(KEY_SHOP_NAMES, true)
        set(v) = sp.edit().putBoolean(KEY_SHOP_NAMES, v).putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()

    /** Hasta dónde se ven los negocios, desde el centro del mapa. */
    var shopReach: ShopReach
        get() = ShopReach.entries.firstOrNull { it.name == sp.getString(KEY_SHOP_REACH, null) } ?: ShopReach.NORMAL
        set(v) = sp.edit().putString(KEY_SHOP_REACH, v.name).putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()

    /** Buscar en internet el horario, el teléfono y lo demás del negocio que se toca. */
    var shopInfo: Boolean
        get() = sp.getBoolean(KEY_SHOP_INFO, true)
        set(v) = sp.edit().putBoolean(KEY_SHOP_INFO, v).apply()

    /** Paradas de colectivo en el fondo. En la app se ven igual. */
    var wallBusStops: Boolean
        get() = sp.getBoolean(KEY_WALL_BUS, true)
        set(v) = sp.edit().putBoolean(KEY_WALL_BUS, v).apply()

    /** Los recorridos del subte en el mapa, también en el fondo. */
    var subte: Boolean
        get() = sp.getBoolean(KEY_SUBTE, false)
        set(v) = sp.edit().putBoolean(KEY_SUBTE, v).putLong(KEY_TRANSIT_REV, System.nanoTime()).apply()

    /** La línea de colectivo puesta en el mapa y su ramal, o [Transit.ALL]. Se cambia con [Transit.show]. */
    var bus: Pair<String, Int>?
        get() = sp.getString(KEY_BUS, null)?.let { it.substringBeforeLast('|') to (it.substringAfterLast('|').toIntOrNull() ?: Transit.ALL) }
        set(v) = sp.edit().putString(KEY_BUS, v?.let { "${it.first}|${it.second}" }).putLong(KEY_TRANSIT_REV, System.nanoTime()).apply()

    /** Niebla de guerra: tapa lo que todavía no se caminó, y cuánto lo tapa. */
    var fog: Boolean
        get() = sp.getBoolean(KEY_FOG, false)
        set(v) = sp.edit().putBoolean(KEY_FOG, v).putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()

    var fogDensity: Float
        get() = sp.getFloat(KEY_FOG_DENSITY, 0.78f).coerceIn(MIN_FOG, MAX_FOG)
        set(v) = sp.edit().putFloat(KEY_FOG_DENSITY, v).putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()

    /** El clima: si va, si se ve junto al reloj, si se ve sobre el mapa y cuánto se nota ahí. */
    var weather: Boolean
        get() = sp.getBoolean(KEY_WEATHER, true)
        set(v) = sp.edit().putBoolean(KEY_WEATHER, v).apply()

    var weatherClock: Boolean
        get() = sp.getBoolean(KEY_WEATHER_CLOCK, true)
        set(v) = sp.edit().putBoolean(KEY_WEATHER_CLOCK, v).apply()

    var weatherMap: Boolean
        get() = sp.getBoolean(KEY_WEATHER_MAP, true)
        set(v) = sp.edit().putBoolean(KEY_WEATHER_MAP, v).apply()

    var weatherForce: Float
        get() = sp.getFloat(KEY_WEATHER_FORCE, 0.65f).coerceIn(MIN_WEATHER, 1f)
        set(v) = sp.edit().putFloat(KEY_WEATHER_FORCE, v).apply()

    /** Marca en las apps con avisos y barra de la canción que suena. Sin el permiso de Android no se ve ninguna. */
    var noticeMark: NoticeMark
        get() = NoticeMark.entries.firstOrNull { it.name == sp.getString(KEY_NOTICE_MARK, null) } ?: NoticeMark.PUNTO
        set(v) = sp.edit().putString(KEY_NOTICE_MARK, v.name).apply()

    var musicBar: Boolean
        get() = sp.getBoolean(KEY_MUSIC_BAR, true)
        set(v) = sp.edit().putBoolean(KEY_MUSIC_BAR, v).apply()

    /** Sonidos de la app: si van, si también los hay al tocar botones, a qué volumen y de qué juego (null: el de la paleta). */
    var sounds: Boolean
        get() = sp.getBoolean(KEY_SOUNDS, true)
        set(v) = sp.edit().putBoolean(KEY_SOUNDS, v).apply()

    var soundTaps: Boolean
        get() = sp.getBoolean(KEY_SOUND_TAPS, true)
        set(v) = sp.edit().putBoolean(KEY_SOUND_TAPS, v).apply()

    var soundVolume: Float
        get() = sp.getFloat(KEY_SOUND_VOLUME, 0.6f).coerceIn(0.05f, 1f)
        set(v) = sp.edit().putFloat(KEY_SOUND_VOLUME, v).apply()

    var soundSet: SoundSet?
        get() = sp.getString(KEY_SOUND_SET, null)?.let { name -> SoundSet.entries.firstOrNull { it.name == name } }
        set(v) = sp.edit().putString(KEY_SOUND_SET, v?.name).apply()

    /** Rubros que no se dibujan en el fondo. */
    fun hiddenOnWallpaper(): Set<String> = if (wallBusStops) emptySet() else setOf("bus_stop")

    /** Cuánto se inclina el mapa en 3D, en grados. */
    var tiltAmount: Float
        get() = sp.getFloat(KEY_TILT_AMOUNT, 50f).coerceIn(MIN_TILT, MAX_TILT)
        set(v) = sp.edit().putFloat(KEY_TILT_AMOUNT, v).apply()

    /** Inclinación que corresponde ahora: 0 con el 3D apagado. */
    val tilt: Double get() = if (tilt3d) tiltAmount.toDouble() else 0.0

    var tilt3d: Boolean
        get() = sp.getBoolean(KEY_TILT, false)
        set(v) = sp.edit().putBoolean(KEY_TILT, v).apply()

    /** Hacia dónde mira la cámara, en grados: 0 deja el norte arriba. */
    var bearing: Float
        get() = sp.getFloat(KEY_BEARING, 0f).coerceIn(-180f, 180f)
        set(v) = sp.edit().putFloat(KEY_BEARING, v).apply()

    /** Cómo se acomodan las apps en la pantalla de inicio, y su tamaño. */
    var appsLayout: AppsLayout
        get() = AppsLayout.entries.firstOrNull { it.name == sp.getString(KEY_APPS_LAYOUT, null) } ?: AppsLayout.DERECHA
        set(v) = sp.edit().putString(KEY_APPS_LAYOUT, v.name).apply()

    var appsSize: Float
        get() = sp.getFloat(KEY_APPS_SIZE, 1f).coerceIn(MIN_APPS, MAX_APPS)
        set(v) = sp.edit().putFloat(KEY_APPS_SIZE, v).apply()

    var drawerOrder: DrawerOrder
        get() = DrawerOrder.entries.firstOrNull { it.name == sp.getString(KEY_DRAWER, null) } ?: DrawerOrder.GRUPOS
        set(v) = sp.edit().putString(KEY_DRAWER, v.name).apply()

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

    /** Cómo se mueve el mapa del fondo. Quien había apagado el giro en la 0.6 sigue con el mapa quieto. */
    var motion: Motion
        get() = Motion.entries.firstOrNull { it.name == sp.getString(KEY_MOTION, null) }
            ?: if (sp.getBoolean("rotate", true)) Motion.SUAVE else Motion.QUIETO
        set(v) = sp.edit().putString(KEY_MOTION, v.name).apply()

    /** Reloj del inicio. Viene apagado porque mucha gente ya tiene uno en un widget. */
    var clock: Boolean
        get() = sp.getBoolean(KEY_CLOCK, false)
        set(v) = sp.edit().putBoolean(KEY_CLOCK, v).apply()

    /** La barra con los días de la semana, debajo de la hora. */
    var clockWeek: Boolean
        get() = sp.getBoolean(KEY_CLOCK_WEEK, true)
        set(v) = sp.edit().putBoolean(KEY_CLOCK_WEEK, v).apply()

    var clockSize: Float
        get() = sp.getFloat(KEY_CLOCK_SIZE, 1f).coerceIn(0.6f, 1.25f)
        set(v) = sp.edit().putFloat(KEY_CLOCK_SIZE, v).apply()

    /** Altura del reloj en la pantalla: 0 arriba de todo, 1 abajo. */
    var clockPlace: Float
        get() = sp.getFloat(KEY_CLOCK_PLACE, 0f).coerceIn(0f, 1f)
        set(v) = sp.edit().putFloat(KEY_CLOCK_PLACE, v).apply()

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

    var clockStyle: ClockStyle
        get() = ClockStyle.entries.firstOrNull { it.name == sp.getString(KEY_CLOCK_STYLE, null) } ?: ClockStyle.SEMANA
        set(v) = sp.edit().putString(KEY_CLOCK_STYLE, v.name).apply()

    /** De qué lado va el reloj. Sin elegir, el que trae cada uno. */
    var clockSide: ClockSide
        get() = ClockSide.entries.firstOrNull { it.name == sp.getString(KEY_CLOCK_SIDE, null) && it in clockStyle.sides } ?: clockStyle.sides.let { if (ClockSide.CENTRO in it) ClockSide.CENTRO else ClockSide.IZQUIERDA }
        set(v) = sp.edit().putString(KEY_CLOCK_SIDE, v.name).apply()

    /** Los botones de cámara, subte y colectivos del inicio: arriba o abajo, y todos o guardados en uno solo. */
    var toolsTop: Boolean
        get() = sp.getBoolean(KEY_TOOLS_TOP, false)
        set(v) = sp.edit().putBoolean(KEY_TOOLS_TOP, v).apply()

    var toolsFold: Boolean
        get() = sp.getBoolean(KEY_TOOLS_FOLD, false)
        set(v) = sp.edit().putBoolean(KEY_TOOLS_FOLD, v).apply()

    var toolsSize: Float
        get() = sp.getFloat(KEY_TOOLS_SIZE, 1f).coerceIn(MIN_TOOLS, MAX_TOOLS)
        set(v) = sp.edit().putFloat(KEY_TOOLS_SIZE, v).apply()

    /** Color del fondo y del dibujo para todos los íconos, aparte para cada paleta; null deja el del estilo. */
    var iconBack: IconTone?
        get() = IconTone.of(sp.getString(KEY_ICON_BACK + "_" + world.file, null))
        set(v) = sp.edit().putString(KEY_ICON_BACK + "_" + world.file, v?.name).apply()

    var iconInk: IconTone?
        get() = IconTone.of(sp.getString(KEY_ICON_INK + "_" + world.file, null))
        set(v) = sp.edit().putString(KEY_ICON_INK + "_" + world.file, v?.name).apply()

    /** Color del reloj, aparte para cada paleta; null deja el de la paleta. */
    var clockInk: IconTone?
        get() = IconTone.of(sp.getString(KEY_CLOCK_INK + "_" + world.file, null))
        set(v) = sp.edit().putString(KEY_CLOCK_INK + "_" + world.file, v?.name).apply()

    /** Aparte para cada paleta. Hasta la 0.25 era uno solo: ese vale donde no se eligió otro. */
    var iconStyle: IconStyle
        get() = (sp.getString(KEY_ICON_STYLE + "_" + world.file, null) ?: sp.getString(KEY_ICON_STYLE, null)).let { name -> IconStyle.entries.firstOrNull { it.name == name } } ?: IconStyle.MAPA
        set(v) = sp.edit().putString(KEY_ICON_STYLE + "_" + world.file, v.name).apply()

    /** El juego de íconos elegido para la paleta puesta; null es el que le toca. También cambia los del mapa, que se dibuja de nuevo. */
    var iconPack: IconPack?
        get() = chosenPack(world)
        set(v) = sp.edit().putString(KEY_ICON_PACK + "_" + world.file, v?.name).putLong(KEY_TWEAKS_REV, System.nanoTime()).apply()

    private fun chosenPack(world: World) = sp.getString(KEY_ICON_PACK + "_" + world.file, null)?.let { name -> IconPack.entries.firstOrNull { it.name == name } }
    fun pack(world: World): IconPack = chosenPack(world) ?: IconPack.of(world)

    /** Los mismos íconos también en la lista de todas las apps. */
    var iconsInList: Boolean
        get() = sp.getBoolean(KEY_ICONS_LIST, true)
        set(v) = sp.edit().putBoolean(KEY_ICONS_LIST, v).apply()

    companion object {
        const val KEY_FOG = "niebla"
        const val KEY_SOUNDS = "sonidos"
        const val KEY_SOUND_TAPS = "sonidos_toques"
        const val KEY_SOUND_VOLUME = "sonidos_volumen"
        const val KEY_SOUND_SET = "sonidos_juego"
        const val KEY_NOTICE_MARK = "notice_mark"
        const val KEY_MUSIC_BAR = "music_bar"
        const val KEY_WEATHER = "weather"
        const val KEY_WEATHER_CLOCK = "weather_clock"
        const val KEY_WEATHER_MAP = "weather_map"
        const val KEY_WEATHER_FORCE = "weather_force"
        const val MIN_WEATHER = 0.2f
        const val KEY_FOG_DENSITY = "niebla_densidad"
        const val MIN_FOG = 0.3f
        const val MAX_FOG = 0.97f
        const val KEY_SHOP_INFO = "negocio_datos"
        const val KEY_WORLD = "world"
        const val KEY_ZOOM = "zoom"
        const val KEY_TILT = "tilt3d"
        const val KEY_BEARING = "bearing"
        const val KEY_APPS_LAYOUT = "apps_layout"
        const val KEY_DRAWER = "drawer_order"
        const val KEY_APP_GROUPS = "app_groups"
        const val KEY_APPS_SIZE = "apps_size"
        const val MIN_APPS = 0.7f
        const val MAX_APPS = 1.4f
        const val KEY_TILT_AMOUNT = "tilt_amount"
        const val MIN_TILT = 15f
        /** Más que esto MapLibre no inclina. */
        const val MAX_TILT = 60f
        const val KEY_SUBTE = "subte"
        const val KEY_BUS = "colectivo"
        const val KEY_TRANSIT_REV = "transporte_rev"
        const val KEY_WALL_BUS = "wall_bus_stops"
        const val KEY_PARALLAX = "parallax"
        const val KEY_MOTION = "motion"
        const val KEY_CLOCK = "clock"
        const val KEY_CLOCK_SIDE = "clock_side"
        const val KEY_TOOLS_TOP = "tools_top"
        const val KEY_TOOLS_SIZE = "tools_size"
        const val MIN_TOOLS = 0.65f
        const val MAX_TOOLS = 1.5f
        const val KEY_TOOLS_FOLD = "tools_fold"
        const val KEY_CLOCK_STYLE = "clock_style"
        const val KEY_SIDE_APPS = "side_apps"
        const val KEY_APP_ICONS = "app_icons"
        const val KEY_ICON_STYLE = "icon_style"
        const val KEY_ICON_PACK = "icon_pack"
        /** Paletas según la hora ([DayCycle]). */
        const val KEY_CYCLE = "day_cycle"
        const val KEY_CLOCK_INK = "clock_ink"
        const val KEY_ICON_BACK = "icon_back"
        const val KEY_ICON_INK = "icon_ink"
        const val KEY_ICONS_LIST = "icons_list"
        const val KEY_CLOCK_WEEK = "clock_week"
        const val KEY_CLOCK_SIZE = "clock_size"
        const val KEY_CLOCK_PLACE = "clock_place"
        const val KEY_TWEAKS = "tweaks_"
        /** Cambia cada vez que se retoca un estilo. */
        const val KEY_NOTES = "notes_json"
        const val KEY_TWEAKS_REV = "tweaks_rev"
        const val KEY_PLACES = "places_json"
        const val KEY_MISSIONS = "missions_json"
        const val KEY_HABITS = "routines_json"
        /** Cambia cada vez que se agrega, cumple o borra una misión o una rutina. */
        const val KEY_MISSIONS_REV = "missions_rev"
        const val KEY_SHOP_NAMES = "shop_names"
        const val KEY_SHOP_REACH = "shop_reach"
        const val KEY_SHOPS_OFF = "shops_off"
        const val KEY_SHOW_PLACES = "show_places"
        const val KEY_SHOW_HUD = "show_hud"
        /** Cambia cada vez que se agrega o borra un lugar. */
        const val KEY_PLACES_REV = "places_rev"
        private const val KEY_LAT = "last_lat"
        private const val KEY_LON = "last_lon"

        /** Si nunca hubo ubicación: el Obelisco, Buenos Aires. */
        const val DEFAULT_LAT = -34.6037
        const val DEFAULT_LON = -58.3816
    }
}
