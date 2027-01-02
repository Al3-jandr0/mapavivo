package com.pronectis.mapavivo

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.view.View
import android.widget.SeekBar
import android.widget.Switch
import java.util.WeakHashMap

/**
 * Los colores de la app, sacados de la paleta del mapa: miniapps, paneles, cajón, botones e íconos.
 * [MiniUi] y [Ui] los leen de acá cada vez, así que lo que se dibuja después de un cambio ya sale bien; lo que queda
 * a la vista se repinta con [bind].
 */
object Skin {
    /** Un juego de colores. Los valores de fábrica son los del azul y rosa de LEONIDA de día y de noche. */
    class Colors(
        /** Fondo de las miniapps y dibujo sobre [accent]. */
        val base: Int = c(0x1B1E3C),
        val field: Int = c(0x2B2F55),
        /** La barra de solapas. */
        val deep: Int = c(0x14162E),
        val accent: Int = c(0xF76CA5),
        /** Títulos de sección. */
        val soft: Int = c(0xFF9CC4),
        /** Textos secundarios de las miniapps. */
        val sub: Int = c(0xB4BBDC),
        /** El segundo color, para lo que avisa o premia, y un tercero para distinguir. */
        val second: Int = c(0xFFB13D),
        val third: Int = c(0x4FE0E6),
        val dim: Int = c(0x6F7BC0),
        /** Paneles que suben desde abajo, con sus campos, textos y el botón principal. */
        val sheet: Int = c(0x1B1C22),
        val sheetField: Int = c(0x2A2C34),
        val muted: Int = c(0xB3B6C0),
        val edge: Int = c(0x50535E),
        val button: Int = c(0xFF7EB6),
        /** Lo claro (elegido, botones del mapa) y lo que se escribe encima. */
        val light: Int = c(0xF8F8F8),
        val dark: Int = c(0x17181C),
        /** Fondo del cajón de apps, apenas transparente. */
        val drawer: Int = 0xF514161C.toInt(),
        /** Carteles y puntos sobre el mapa. */
        val pin: Int = c(0x1B2038),
        val heart: Int = c(0xFF5EA8),
        /** Ficha: tarjetas y vía de los anillos. */
        val card: Int = c(0x38193A),
        val track: Int = c(0x565B8E),
        val fine: Int = c(0x2F7F73),
        val soon: Int = c(0xA66A1F),
        val falling: Int = c(0x9C3350),
        /** Figuras de los ejercicios. */
        val body: Int = c(0xE4E8FF),
        val prop: Int = c(0x969ECD),
        val floor: Int = c(0x505690),
        val idle: Int = c(0x474D82),
        /** Disco liso de los íconos de las apps. */
        val disc: Int = Color.WHITE,
    )

    @Volatile var now = Colors()
        private set
    /** La paleta puesta. */
    @Volatile var world = World.LEONIDA_MISIONES
        private set
    /** Cambia cada vez que cambian los colores. */
    var turn = 0
        private set
    private var key = ""
    private val main = Handler(Looper.getMainLooper())
    private val bound = WeakHashMap<View, (View) -> Unit>()
    private val made = WeakHashMap<Activity, Int>()

    // Referencia fuerte: los ajustes solo guardan una débil.
    private var watch: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun start(app: Application) {
        watchPrefs(app)
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                watchPrefs(app)
                made[activity] = turn
            }
            // El inicio y Ajustes se repintan solos. Las miniapps se arman de nuevo al volver a ellas.
            override fun onActivityStarted(activity: Activity) {
                Sfx.warm(activity)
                if (activity !is HomeActivity && activity !is SettingsActivity && made[activity] != turn) activity.recreate()
            }
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    /** Recién prendido el teléfono, hasta el primer desbloqueo no se puede leer la paleta. */
    private fun watchPrefs(app: Application) {
        if (watch != null || !app.getSystemService(UserManager::class.java).isUserUnlocked) return
        watch = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == Prefs.KEY_WORLD || key == Prefs.KEY_TWEAKS_REV) refresh(app) }
            .also { Prefs(app).sp.registerOnSharedPreferenceChangeListener(it) }
        refresh(app)
    }

    /** Toma los colores de la paleta puesta, con los retoques de quien la usa. */
    fun refresh(context: Context) {
        val look = Look.of(context, Prefs(context).world)
        IconPack.now = Prefs(context).pack(look.world)
        val next = look.world.file + look.color(Tint.ME)
        if (next == key) return
        key = next
        world = look.world
        now = of(look)
        turn++
        Sfx.warm(context)
        main.post { bound.entries.toList().forEach { (view, paint) -> paint(view) } }
    }

    /** Pinta [view] ahora y cada vez que cambien los colores. [paint] no tiene que guardar la vista: la recibe. */
    @Suppress("UNCHECKED_CAST")
    fun <T : View> bind(view: T, paint: (T) -> Unit): T {
        bound[view] = { paint(it as T) }
        paint(view)
        return view
    }

    fun of(look: Look): Colors {
        val world = look.world
        val own = look.color(Tint.ME)
        if (world == World.LEONIDA_MISIONES || world == World.LEONIDA_NOCHE) {
            if (own == world.accent) return Colors()
            val accent = readable(own, c(0x1B1E3C))
            return Colors(accent = accent, button = accent, soft = mix(accent, Color.WHITE, 0.22f), heart = accent)
        }
        // El fondo es la versión casi negra del color que domina el mapa.
        val source = if (Color.luminance(world.ground) < 0.06f) world.ground else if (Color.luminance(world.text) < 0.06f) world.text else world.water
        val base = shade(source, 0.115f, 0.12f, 0.42f)
        val accent = readable(own, base)
        val second = SECOND[world] ?: c(0xFFB13D)
        val sheet = mix(base, c(0x101114), 0.45f)
        val dim = mix(base, accent, 0.5f)
        return Colors(
            base = base,
            field = mix(base, accent, 0.14f),
            deep = mix(base, Color.BLACK, 0.28f),
            accent = accent,
            soft = mix(accent, Color.WHITE, 0.22f),
            sub = mix(Color.WHITE, mix(base, accent, 0.6f), 0.36f),
            second = second,
            third = mix(mix(accent, second, 0.5f), Color.WHITE, 0.45f),
            dim = dim,
            sheet = sheet,
            sheetField = mix(sheet, accent, 0.12f),
            muted = mix(Color.WHITE, mix(base, accent, 0.55f), 0.38f),
            edge = mix(sheet, accent, 0.3f),
            button = accent,
            light = mix(Color.WHITE, accent, 0.12f),
            dark = base,
            drawer = mix(base, Color.BLACK, 0.3f) and 0xFFFFFF or (0xF5 shl 24),
            pin = base,
            heart = accent,
            card = mix(base, second, 0.13f),
            track = mix(base, accent, 0.32f),
            fine = mix(c(0x2F7F73), mix(accent, base, 0.55f), 0.55f),
            soon = mix(c(0xA66A1F), base, 0.15f),
            falling = mix(c(0x9C3330), base, 0.1f),
            body = mix(Color.WHITE, accent, 0.16f),
            prop = mix(base, accent, 0.62f),
            floor = mix(base, accent, 0.34f),
            idle = mix(base, accent, 0.28f),
            disc = mix(Color.WHITE, accent, 0.18f),
        )
    }

    /** Un color de categoría (negocios, lugares, íconos) acercado a la paleta, sin que dejen de distinguirse entre sí. */
    fun tone(world: World, pale: Int, vivid: Int = pale): Int = when {
        world == World.LEONIDA_NOCHE -> vivid
        world.isGta6 -> pale
        Color.luminance(world.ground) < 0.2f -> mix(vivid, world.accent, 0.42f)
        else -> mix(pale, world.accent, 0.35f)
    }

    /** El de un volumen sobre el suelo: en varias paletas de Waypoint el edificio casi no se distingue de la tierra. */
    fun building(world: World): Int {
        if (world.isGta6 || world in World.BUILT_IN_3D) return world.building
        val toward = if (Color.luminance(world.ground) > 0.3f) mix(world.building, c(0x201C18), 0.7f) else world.road
        var color = world.building
        var t = 0f
        while (contrast(color, world.ground) < 1.45f && t < 0.75f) { t += 0.05f; color = mix(world.building, toward, t) }
        return color
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        fun part(shift: Int): Int { val x = a shr shift and 0xFF; val y = b shr shift and 0xFF; return Math.round(x + (y - x) * t) shl shift }
        return 0xFF shl 24 or part(16) or part(8) or part(0)
    }

    fun contrast(a: Int, b: Int): Float {
        val x = Color.luminance(a) + 0.05f
        val y = Color.luminance(b) + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    fun fade(color: Int, alpha: Int) = color and 0xFFFFFF or (alpha shl 24)

    /** Aclara [color] hasta que se lea sobre [back]. */
    private fun readable(color: Int, back: Int): Int {
        var out = color
        var t = 0f
        while (contrast(out, back) < 4.5f && t < 0.9f) { t += 0.1f; out = mix(color, Color.WHITE, t) }
        return out
    }

    /** El mismo tono con otra luz y la saturación entre [low] y [high] (HSL). */
    private fun shade(color: Int, light: Float, low: Float, high: Float): Int {
        val r = Color.red(color) / 255f; val g = Color.green(color) / 255f; val b = Color.blue(color) / 255f
        val max = maxOf(r, g, b); val min = minOf(r, g, b)
        val span = max - min
        val mid = (max + min) / 2
        val s = (if (span == 0f) 0f else span / (1 - kotlin.math.abs(2 * mid - 1))).coerceIn(low, high)
        val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
        val v = light + s * minOf(light, 1 - light)
        return Color.HSVToColor(floatArrayOf(hsv[0], if (v == 0f) 0f else 2 * (1 - light / v), v))
    }

    private fun c(rgb: Int) = rgb or (0xFF shl 24)

    private val SECOND: Map<World, Int> by lazy {
        mapOf(
            World.VICE_SUNSET to 0xFFD483, World.VICE_NEON to 0xFF4FAE, World.LEONIDA to 0xFFC987, World.LOS_SANTOS to 0xF2C14E,
            World.OLD_WEST to 0xD9694A, World.NIGHT_CITY to 0xFF5A5F, World.PIXEL to 0xF0C05A, World.GREEN_TERMINAL to 0xE2F58A, World.MOJAVE to 0xF07A4A,
            World.SAN_ANDREAS to 0x8FC46A, World.HEAT to 0x7FB2FF, World.RIVIA to 0xD98A5B, World.VICE_COAST to 0x7FE0B0,
            World.LIBERTY to 0x9FC3D6, World.CTOS to 0xFFD166, World.HYRULE to 0xE6C65C, World.SKYRIM to 0xE0B870,
            World.LANDS_BETWEEN to 0xE0895A, World.HORIZON to 0xFFC75F, World.ASSASSIN to 0xE5705F, World.FAR_CRY to 0xF08A4B,
            World.GHOST to 0xE0685A, World.BRIDGES to 0xF2B45C, World.HORIZON_WILDS to 0x6FC7D9, World.SPIDER to 0x6CCBE6,
            World.HOGWARTS to 0xD47C6A, World.STARFIELD to 0xF0A35E, World.KINGDOM to 0xD9705A, World.SAINTS to 0xFFD166,
            World.JUST_CAUSE to 0xFFB86B, World.MAFIA to 0xD9705A,
        ).mapValues { c(it.value) }
    }
}

/** Una llave con los colores de la paleta. */
fun Switch.skin() = apply {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    thumbTintList = ColorStateList(states, intArrayOf(Skin.now.button, Skin.now.muted))
    trackTintList = ColorStateList(states, intArrayOf(Skin.fade(Skin.now.button, 130), Skin.fade(Skin.now.muted, 90)))
}

/** Un deslizador con los colores de la paleta. */
fun SeekBar.skin() = apply {
    thumbTintList = ColorStateList.valueOf(Skin.now.button)
    progressTintList = ColorStateList.valueOf(Skin.now.button)
    progressBackgroundTintList = ColorStateList.valueOf(Skin.now.muted)
}
