package com.pronectis.mapavivo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Con qué dibujos se arma un juego de íconos. [prefix] es cómo empiezan sus archivos; los de base no llevan. */
enum class GlyphSet(val prefix: String, val spare: String? = null) {
    /** Línea de Lucide para las apps y siluetas de Material para el mapa: los de siempre. */
    BASE(""),
    /** Phosphor: lleno, fino y en dos tonos. */
    SOLID("s_"), THIN("t_"), DUO("d_"),
    /** Pixelarticons. */
    PIXEL("p_"),
    /** Game-icons: grabados de fantasía y de época. */
    RUNE("r_"),
    /** Material Symbols de esquinas rectas. */
    SHARP("k_"),
    /** Siluetas macizas de cartel: Material Design Icons, Temaki y Maki. El del desierto tiene algunas propias y el resto las toma de ahí. */
    WASTE("f_"), DESERT("v_", "f_"),
}

/** La forma de la placa. */
enum class Plate { CIRCLE, ROUND, SQUARE, HEX, OCTAGON, DIAMOND, SHIELD, BANNER, CHAMFER, TILT, POSTER, BRUSH, INK }

/** El terminado de la placa. */
enum class Finish { FLAT, RING, DOUBLE, GLOW, BEVEL, SHADE }

/** Un juego de íconos por cada juego que inspira una paleta: dibujos, forma y terminado. Los colores los pone la paleta. */
enum class IconPack(val title: String, val set: GlyphSet, val plate: Plate, val finish: Finish) {
    GTA_6("GTA 6", GlyphSet.BASE, Plate.CIRCLE, Finish.FLAT),
    GTA_5("GTA 5", GlyphSet.SOLID, Plate.ROUND, Finish.FLAT),
    RED_DEAD("Red Dead", GlyphSet.RUNE, Plate.POSTER, Finish.DOUBLE),
    CYBERPUNK("Cyberpunk", GlyphSet.SHARP, Plate.CHAMFER, Finish.GLOW),
    MINECRAFT("Minecraft", GlyphSet.PIXEL, Plate.SQUARE, Finish.BEVEL),
    FALLOUT("Fallout", GlyphSet.WASTE, Plate.SQUARE, Finish.RING),
    NEW_VEGAS("New Vegas", GlyphSet.DESERT, Plate.POSTER, Finish.RING),
    SAN_ANDREAS("San Andreas", GlyphSet.SOLID, Plate.SQUARE, Finish.DOUBLE),
    NFS("NFS Heat", GlyphSet.SHARP, Plate.TILT, Finish.GLOW),
    WITCHER("The Witcher", GlyphSet.RUNE, Plate.DIAMOND, Finish.DOUBLE),
    VICE_CITY("Vice City", GlyphSet.DUO, Plate.CIRCLE, Finish.GLOW),
    GTA_4("GTA 4", GlyphSet.SOLID, Plate.SQUARE, Finish.SHADE),
    WATCH_DOGS("Watch Dogs", GlyphSet.THIN, Plate.HEX, Finish.RING),
    ZELDA("Zelda", GlyphSet.RUNE, Plate.CIRCLE, Finish.GLOW),
    SKYRIM("Skyrim", GlyphSet.RUNE, Plate.DIAMOND, Finish.RING),
    ELDEN_RING("Elden Ring", GlyphSet.RUNE, Plate.CIRCLE, Finish.DOUBLE),
    FORZA("Forza", GlyphSet.SOLID, Plate.TILT, Finish.SHADE),
    ASSASSIN("Assassin's", GlyphSet.RUNE, Plate.HEX, Finish.DOUBLE),
    FAR_CRY("Far Cry", GlyphSet.SOLID, Plate.BRUSH, Finish.FLAT),
    TSUSHIMA("Tsushima", GlyphSet.RUNE, Plate.INK, Finish.FLAT),
    STRANDING("Death Stranding", GlyphSet.THIN, Plate.OCTAGON, Finish.RING),
    HORIZON("Horizon", GlyphSet.DUO, Plate.HEX, Finish.DOUBLE),
    SPIDER_MAN("Spider-Man", GlyphSet.SOLID, Plate.OCTAGON, Finish.DOUBLE),
    HOGWARTS("Hogwarts", GlyphSet.RUNE, Plate.SHIELD, Finish.DOUBLE),
    STARFIELD("Starfield", GlyphSet.THIN, Plate.CIRCLE, Finish.RING),
    KINGDOM("Kingdom Come", GlyphSet.RUNE, Plate.BANNER, Finish.DOUBLE),
    SAINTS("Saints Row", GlyphSet.SOLID, Plate.SHIELD, Finish.FLAT),
    JUST_CAUSE("Just Cause", GlyphSet.SHARP, Plate.CHAMFER, Finish.FLAT),
    MAFIA("Mafia", GlyphSet.DUO, Plate.OCTAGON, Finish.DOUBLE),
    ;

    /** Placa oscura con el dibujo encendido, en vez de placa lisa. */
    val lit get() = finish == Finish.RING || finish == Finish.GLOW

    /** Una sola tinta: los negocios del mapa van encendidos sobre oscuro, como en la pantalla de una terminal. */
    val mono get() = this == FALLOUT || this == NEW_VEGAS

    /** Cuánto de la placa ocupa el dibujo: en las formas con punta entra menos. */
    val fill get() = when (plate) {
        Plate.DIAMOND -> 0.46f
        Plate.SHIELD, Plate.BANNER, Plate.HEX, Plate.TILT -> 0.52f
        else -> if (mono) 0.68f else if (set == GlyphSet.BASE) 0.56f else 0.58f
    }

    /** El dibujo que en este juego corresponde a [base]; si no tiene uno propio, el mismo. */
    @SuppressLint("DiscouragedApi") // Los nombres se arman con el prefijo del juego.
    fun glyph(context: Context, base: Int): Int = if (set == GlyphSet.BASE) base else found.getOrPut(set.prefix to base) {
        val name = context.resources.getResourceEntryName(base)
        listOfNotNull(set.prefix, set.spare).firstNotNullOfOrNull { prefix -> context.resources.getIdentifier(prefix + name, "drawable", context.packageName).takeIf { it != 0 } } ?: base
    }

    /** La placa sola de un ícono de app, de [size] de lado. Devuelve cuánto tiene que medir el dibujo. */
    fun plate(canvas: Canvas, size: Float, back: Int, front: Int): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Lo que brilla necesita aire alrededor.
        val air = if (finish == Finish.GLOW) size * 0.05f else 0f
        val box = RectF(air, air, size - air, size - air)
        val path = shape(plate, box)
        if (finish == Finish.GLOW) {
            paint.color = front
            paint.maskFilter = BlurMaskFilter(size * 0.06f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(path, paint)
            paint.maskFilter = null
        }
        paint.color = back
        canvas.drawPath(path, paint)
        canvas.save()
        canvas.clipPath(path)
        when (finish) {
            Finish.SHADE -> { paint.color = Color.argb(46, 0, 0, 0); canvas.drawRect(0f, size / 2f, size, size, paint) }
            Finish.BEVEL -> {
                val w = size / 12f
                paint.color = Color.argb(90, 255, 255, 255)
                canvas.drawRect(0f, 0f, size, w, paint); canvas.drawRect(0f, 0f, w, size, paint)
                paint.color = Color.argb(90, 0, 0, 0)
                canvas.drawRect(0f, size - w, size, size, paint); canvas.drawRect(size - w, 0f, size, size, paint)
            }
            else -> Unit
        }
        canvas.restore()
        val line = when (finish) { Finish.RING -> 0.05f; Finish.GLOW -> 0.04f; Finish.DOUBLE -> 0.025f; else -> 0f }
        if (line > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * line
            paint.color = front
            val inset = if (finish == Finish.DOUBLE) size * 0.07f else size * line / 2f
            canvas.drawPath(shape(plate, RectF(box).apply { inset(inset, inset) }), paint)
        }
        return size * fill
    }

    companion object {
        private val found = java.util.concurrent.ConcurrentHashMap<Pair<String, Int>, Int>()

        /** El de la paleta puesta. Lo pone [Skin], que se entera de cada cambio. */
        @Volatile var now = GTA_6

        /** El que le toca a cada paleta. */
        fun of(world: World): IconPack = when (world) {
            World.LEONIDA_MISIONES, World.LEONIDA_NOCHE, World.VICE_SUNSET, World.VICE_NEON, World.LEONIDA -> GTA_6
            World.LOS_SANTOS -> GTA_5
            World.OLD_WEST -> RED_DEAD
            World.NIGHT_CITY -> CYBERPUNK
            World.PIXEL -> MINECRAFT
            World.GREEN_TERMINAL -> FALLOUT
            World.MOJAVE -> NEW_VEGAS
            World.SAN_ANDREAS -> SAN_ANDREAS
            World.HEAT -> NFS
            World.RIVIA -> WITCHER
            World.VICE_COAST -> VICE_CITY
            World.LIBERTY -> GTA_4
            World.CTOS -> WATCH_DOGS
            World.HYRULE -> ZELDA
            World.SKYRIM -> SKYRIM
            World.LANDS_BETWEEN -> ELDEN_RING
            World.HORIZON -> FORZA
            World.ASSASSIN -> ASSASSIN
            World.FAR_CRY -> FAR_CRY
            World.GHOST -> TSUSHIMA
            World.BRIDGES -> STRANDING
            World.HORIZON_WILDS -> HORIZON
            World.SPIDER -> SPIDER_MAN
            World.HOGWARTS -> HOGWARTS
            World.STARFIELD -> STARFIELD
            World.KINGDOM -> KINGDOM
            World.SAINTS -> SAINTS
            World.JUST_CAUSE -> JUST_CAUSE
            World.MAFIA -> MAFIA
        }

        /** El contorno de [plate] dentro de [box]. */
        fun shape(plate: Plate, box: RectF): Path = Path().apply {
            val w = box.width()
            val h = box.height()
            fun points(vararg at: Float) {
                for (i in at.indices step 2) { val x = box.left + at[i] * w; val y = box.top + at[i + 1] * h; if (i == 0) moveTo(x, y) else lineTo(x, y) }
                close()
            }
            fun round(vararg wave: Float) {
                // Un círculo desparejo: cada número corre un poco el borde.
                val n = wave.size
                fun at(i: Int): Pair<Float, Float> { val k = Math.floorMod(i, n); val a = 2 * PI * k / n - PI / 2; val r = 0.5f * wave[k]; return box.centerX() + (w * r * cos(a)).toFloat() to box.centerY() + (h * r * sin(a)).toFloat() }
                val start = at(0).let { a -> at(1).let { (a.first + it.first) / 2 to (a.second + it.second) / 2 } }
                moveTo(start.first, start.second)
                for (i in 1..n) { val p = at(i); val q = at(i + 1); quadTo(p.first, p.second, (p.first + q.first) / 2, (p.second + q.second) / 2) }
                close()
            }
            when (plate) {
                Plate.CIRCLE -> addOval(box, Path.Direction.CW)
                Plate.ROUND -> addRoundRect(box, w * 0.24f, h * 0.24f, Path.Direction.CW)
                Plate.SQUARE -> points(0.04f, 0.04f, 0.96f, 0.04f, 0.96f, 0.96f, 0.04f, 0.96f)
                Plate.HEX -> points(0.5f, 0f, 0.94f, 0.25f, 0.94f, 0.75f, 0.5f, 1f, 0.06f, 0.75f, 0.06f, 0.25f)
                Plate.OCTAGON -> points(0.29f, 0f, 0.71f, 0f, 1f, 0.29f, 1f, 0.71f, 0.71f, 1f, 0.29f, 1f, 0f, 0.71f, 0f, 0.29f)
                Plate.DIAMOND -> points(0.5f, 0f, 1f, 0.5f, 0.5f, 1f, 0f, 0.5f)
                Plate.SHIELD -> {
                    moveTo(box.left + w * 0.06f, box.top + h * 0.05f); lineTo(box.left + w * 0.94f, box.top + h * 0.05f); lineTo(box.left + w * 0.94f, box.top + h * 0.5f)
                    quadTo(box.left + w * 0.92f, box.top + h * 0.82f, box.left + w * 0.5f, box.bottom)
                    quadTo(box.left + w * 0.08f, box.top + h * 0.82f, box.left + w * 0.06f, box.top + h * 0.5f); close()
                }
                Plate.BANNER -> points(0.08f, 0f, 0.92f, 0f, 0.92f, 1f, 0.5f, 0.84f, 0.08f, 1f)
                Plate.CHAMFER -> points(0.04f, 0.04f, 0.74f, 0.04f, 0.96f, 0.26f, 0.96f, 0.96f, 0.26f, 0.96f, 0.04f, 0.74f)
                Plate.TILT -> points(0.2f, 0.1f, 1f, 0.1f, 0.8f, 0.9f, 0f, 0.9f)
                Plate.POSTER -> points(0.16f, 0.02f, 0.84f, 0.02f, 0.84f, 0.1f, 0.96f, 0.1f, 0.96f, 0.9f, 0.84f, 0.9f, 0.84f, 0.98f, 0.16f, 0.98f, 0.16f, 0.9f, 0.04f, 0.9f, 0.04f, 0.1f, 0.16f, 0.1f)
                // Un brochazo: los costados deshilachados.
                Plate.BRUSH -> points(0.06f, 0.14f, 0.3f, 0.1f, 0.6f, 0.06f, 0.97f, 0.03f, 0.9f, 0.13f, 1f, 0.2f, 0.93f, 0.31f, 0.99f, 0.42f, 0.92f, 0.5f, 0.98f, 0.63f, 0.91f, 0.7f, 0.96f, 0.84f, 0.7f, 0.9f, 0.4f, 0.93f, 0.03f, 0.98f, 0.1f, 0.87f, 0f, 0.8f, 0.07f, 0.69f, 0.01f, 0.58f, 0.08f, 0.49f, 0.02f, 0.36f, 0.09f, 0.27f)
                Plate.INK -> round(1f, 0.96f, 1.05f, 0.98f, 1.03f, 0.93f, 1.02f, 1f, 0.94f, 1.05f, 0.97f, 1.04f, 0.95f, 1.01f)
            }
        }
    }
}
