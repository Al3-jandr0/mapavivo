package com.pronectis.mapavivo

import android.app.AlarmManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.AlarmClock
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

enum class ClockSide(val title: String, val align: Paint.Align) { IZQUIERDA("Izquierda", Paint.Align.LEFT), CENTRO("Centro", Paint.Align.CENTER), DERECHA("Derecha", Paint.Align.RIGHT) }

/** Lo que se pinta aparte en el reloj. El fondo es el velo de atrás y el halo de las letras. */
enum class ClockPart(val title: String, private val key: String) {
    HORA("Hora", ""), MINUTOS("Minutos", "_min"), FONDO("Fondo", "_back");

    fun key(world: World) = Prefs.KEY_CLOCK_INK + key + "_" + world.file

    /** El color elegido; null si es automático. */
    fun color(prefs: Prefs): Int? = prefs.clockColor(this)?.let { text -> IconTone.of(text)?.color(prefs.world) ?: parse(text) }

    /** Solo para el fondo: ni velo ni halo. */
    fun isNone(prefs: Prefs) = this == FONDO && prefs.clockColor(this) == NONE

    companion object {
        const val NONE = "NINGUNO"
        fun write(color: Int) = "#%06X".format(Locale.ROOT, color and 0xFFFFFF)
        fun parse(text: String): Int? = if (Regex("#[0-9a-fA-F]{6}").matches(text)) text.drop(1).toIntOrNull(16)?.let { it or 0xFF000000.toInt() } else null
    }
}

/** Los cuatro relojes de los bocetos. El chico y el gigante llevan la fecha del otro lado: no van al medio. */
enum class ClockStyle(val title: String, val sides: List<ClockSide>) {
    SEMANA("Semana", ClockSide.entries), FECHA("Fecha", ClockSide.entries),
    COSTADO("Chico", listOf(ClockSide.IZQUIERDA, ClockSide.DERECHA)), GIGANTE("Gigante", listOf(ClockSide.IZQUIERDA, ClockSide.DERECHA))
}

/** Reloj del inicio, con los colores del mapa. */
class ClockPainter(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val face: Typeface = try {
        Typeface.createFromAsset(context.assets, "fonts/BarlowCondensed-Bold.ttf")
    } catch (_: RuntimeException) { Typeface.DEFAULT_BOLD }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val veil = Paint()
    /** El fondo elegido a mano; con [bare], ninguno. */
    private var back: Int? = null
    private var bare = false
    /** Dónde quedó dibujado el clima, con lugar para el dedo; null si no está. */
    var weatherSpot: RectF? = null
        private set

    private fun weather(prefs: Prefs) = if (prefs.weatherClock) Weather.now(context, prefs) else null

    /** Dónde va el reloj con los ajustes de ahora. Sirve también para que la tarjeta de misión no se le encime. */
    fun area(prefs: Prefs, viewW: Int, viewH: Int): RectF {
        val unit = density * prefs.clockSize
        val below = if (weather(prefs) == null) 0f else WEATHER_DP
        val height = when (prefs.clockStyle) {
            ClockStyle.SEMANA -> (if (prefs.clockWeek) TIME_DP + WEEK_DP else TIME_DP) + below
            ClockStyle.FECHA -> (if (prefs.clockWeek) 132f else 104f) + below
            ClockStyle.COSTADO -> if (prefs.clockWeek && below > 0) 78f else 56f
            ClockStyle.GIGANTE -> 258f
        } * unit
        val top = TOP_DP * density + (viewH - (TOP_DP + BOTTOM_DP) * density - height).coerceAtLeast(0f) * prefs.clockPlace
        val edge = EDGE_DP * density
        if (prefs.clockStyle == ClockStyle.COSTADO) return RectF(edge, top, viewW - edge, top + height)
        // El gigante ocupa media pantalla: lo que queda al lado sigue siendo mapa.
        val wide = (if (prefs.clockStyle == ClockStyle.GIGANTE) 150f else WIDTH_DP) * unit
        val left = when (prefs.clockSide) {
            ClockSide.IZQUIERDA -> edge
            ClockSide.CENTRO -> (viewW - wide) / 2f
            ClockSide.DERECHA -> viewW - edge - wide
        }
        return RectF(left.coerceAtLeast(0f), top, (left + wide).coerceAtMost(viewW.toFloat()), top + height)
    }

    fun draw(canvas: Canvas, prefs: Prefs, look: Look, viewW: Int, viewH: Int) {
        val area = area(prefs, viewW, viewH)
        val unit = density * prefs.clockSize
        val color = ink(prefs, look)
        // Si el color elegido es el mismo que resalta, lo resaltado pasa al de las letras de la paleta.
        val accent = look.color(Tint.ME).let { if (near(it, color)) look.color(Tint.TEXT) else it }
        bare = ClockPart.FONDO.isNone(prefs)
        back = ClockPart.FONDO.color(prefs)
        val minutes = ClockPart.MINUTOS.color(prefs)
        if (!bare) veil(canvas, look, color, area, viewW, if (prefs.clockStyle == ClockStyle.GIGANTE) 0x70 else 0xB8)
        val side = prefs.clockSide
        // Los renglones que acompañan a la hora chica o gigante van del lado contrario.
        val other = if (side == ClockSide.DERECHA) ClockSide.IZQUIERDA else ClockSide.DERECHA
        val x = when (side) { ClockSide.IZQUIERDA -> area.left; ClockSide.CENTRO -> area.centerX(); ClockSide.DERECHA -> area.right }
        text.textAlign = side.align
        shade(color)
        text.color = color

        val time = LocalTime.now()
        val hour = if (DateFormat.is24HourFormat(context)) "%02d".format(Locale.ROOT, time.hour) else "${(time.hour + 11) % 12 + 1}"
        val minute = "%02d".format(Locale.ROOT, time.minute)
        val today = LocalDate.now()
        val sky = weather(prefs)
        weatherSpot = null
        when (prefs.clockStyle) {
            ClockStyle.SEMANA -> {
                text.textSize = 92f * unit
                time(canvas, hour, minute, x, area.top + 72f * unit, color, minutes)
                if (prefs.clockWeek) week(canvas, side, x, area.top, viewW, unit, color, accent, today)
                sky?.let { weatherLine(canvas, it, side, x, area.bottom - 7f * unit, unit, color) }
            }
            ClockStyle.FECHA -> {
                text.textSize = 132f * unit
                time(canvas, hour, minute, x, area.top + 98f * unit, color, minutes)
                text.textSize = 21f * unit
                if (prefs.clockWeek) canvas.drawText(today.format(LONG_DATE), x, area.top + 126f * unit, text)
                sky?.let { weatherLine(canvas, it, side, x, area.bottom - 7f * unit, unit, color) }
            }
            ClockStyle.COSTADO -> {
                text.textSize = 66f * unit
                time(canvas, hour, minute, x, area.top + 51f * unit, color, minutes)
                sideText(canvas, other, viewW, area.top + 21f * unit, unit, color, if (prefs.clockWeek) listOfNotNull(today.format(SHORT_DATE), alarm() ?: today.format(MONTH)) else emptyList(), sky)
            }
            ClockStyle.GIGANTE -> {
                text.textSize = 172f * unit
                canvas.drawText(hour.padStart(2, '0'), x, area.top + 124f * unit, text)
                text.color = minutes ?: if (isLight(color)) accent else deep(accent)
                shade(text.color)
                canvas.drawText(minute, x, area.top + 254f * unit, text)
                shade(color)
                sideText(canvas, other, viewW, area.top + 21f * unit, unit, color, if (prefs.clockWeek) listOfNotNull(today.format(SHORT_DATE), today.format(MONTH), alarm()) else emptyList(), sky)
            }
        }
    }

    /** Un velo del color del suelo (o el contrario, si las letras son tan claras u oscuras como el suelo), para que los íconos del mapa no se mezclen con los números. */
    private fun veil(canvas: Canvas, look: Look, color: Int, area: RectF, viewW: Int, strength: Int) {
        val lightGround = Color.luminance(look.color(Tint.GROUND)) > 0.25f
        val ground = (back ?: if (isLight(color) != lightGround) look.color(Tint.GROUND) else if (lightGround) Icons.DARK else PALE) and 0xFFFFFF
        val from = area.top - 40f * density
        val to = area.bottom + 24f * density
        veil.shader = LinearGradient(0f, from, 0f, to, intArrayOf(ground, ground or (strength shl 24), ground or (strength shl 24), ground),
            floatArrayOf(0f, 0.3f, 0.8f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, from, viewW.toFloat(), to, veil)
    }

    /** La sombra separa la hora del mapa, sea claro u oscuro. */
    private fun shade(color: Int) {
        if (bare) { text.clearShadowLayer(); return }
        text.setShadowLayer(7f * density, 0f, 1.5f * density, back?.let { Skin.fade(it, 210) } ?: if (isLight(color)) Color.argb(190, 0, 0, 0) else Color.argb(210, 255, 255, 255))
    }

    /** La hora en un renglón, con los minutos de otro color si se eligió. */
    private fun time(canvas: Canvas, hour: String, minute: String, x: Float, y: Float, color: Int, minutes: Int?) {
        if (minutes == null) { canvas.drawText("$hour:$minute", x, y, text); return }
        val align = text.textAlign
        val first = text.measureText("$hour:")
        val wide = first + text.measureText(minute)
        val left = when (align) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - wide / 2; else -> x - wide }
        text.textAlign = Paint.Align.LEFT
        canvas.drawText("$hour:", left, y, text)
        text.color = minutes
        shade(minutes)
        canvas.drawText(minute, left + first, y, text)
        text.color = color
        shade(color)
        text.textAlign = align
    }

    /** El color de la paleta, más oscuro para leerse sobre un mapa claro. */
    private fun deep(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[1] = (hsv[1] * 1.9f).coerceAtMost(0.85f)
        hsv[2] *= 0.82f
        return Color.HSVToColor(hsv)
    }

    /** El dibujo del cielo, la temperatura y cómo está. [x] es el borde o el medio, según [side]. */
    private fun weatherLine(canvas: Canvas, now: WeatherHour, side: ClockSide, x: Float, y: Float, unit: Float, color: Int) {
        text.textAlign = Paint.Align.LEFT
        text.textSize = 21f * unit
        text.color = color
        val label = "${now.temp}°  ${now.sky.title}"
        val icon = 21f * unit
        val wide = icon + 7f * unit + text.measureText(label)
        val left = when (side) { ClockSide.IZQUIERDA -> x; ClockSide.CENTRO -> x - wide / 2; ClockSide.DERECHA -> x - wide }
        val top = y - 18f * unit
        context.getDrawable(now.sky.glyph(now.day))?.mutate()?.run {
            setTint(color)
            setBounds(left.toInt(), top.toInt(), (left + icon).toInt(), (top + icon).toInt())
            draw(canvas)
        }
        canvas.drawText(label, left + icon + 7f * unit, y, text)
        val air = maxOf(0f, 44f * density - icon) / 2
        weatherSpot = RectF(left - 12f * density, top - air, left + wide + 12f * density, top + icon + air)
    }

    /** Renglones contra un borde: la fecha, la próxima alarma y el clima. */
    private fun sideText(canvas: Canvas, side: ClockSide, viewW: Int, top: Float, unit: Float, color: Int, lines: List<String>, sky: WeatherHour?) {
        text.textAlign = side.align
        val x = if (side == ClockSide.DERECHA) viewW - EDGE_DP * density else EDGE_DP * density
        text.textSize = 20f * unit
        text.color = color
        lines.forEachIndexed { i, line -> canvas.drawText(line, x, top + i * 24f * unit, text) }
        sky?.let { weatherLine(canvas, it, side, x, top + lines.size * 25f * unit, unit, color) }
    }

    private fun alarm(): String? = try {
        context.getSystemService(AlarmManager::class.java).nextAlarmClock?.let {
            val at = Instant.ofEpochMilli(it.triggerTime).atZone(ZoneId.systemDefault())
            // Más allá de un día, la hora sola confunde.
            if (it.triggerTime - System.currentTimeMillis() > DAY_MS) null else "Alarma " + DateFormat.getTimeFormat(context).format(java.util.Date.from(at.toInstant()))
        }
    } catch (_: RuntimeException) { null }

    private fun week(canvas: Canvas, side: ClockSide, anchor: Float, top: Float, viewW: Int, unit: Float, color: Int, accent: Int, today: LocalDate) {
        val monday = today.minusDays(today.dayOfWeek.value - 1L)
        // Con el reloj grande en una pantalla angosta, los días se juntan para entrar.
        val half = 14f * unit
        val step = minOf(44f * unit, (viewW - 2 * EDGE_DP * density - 2 * half) / 6f)
        val middle = when (side) { ClockSide.IZQUIERDA -> anchor + half + 3 * step; ClockSide.CENTRO -> anchor; ClockSide.DERECHA -> anchor - half - 3 * step }
        text.textAlign = Paint.Align.CENTER
        for (i in 0 until 7) {
            val day = monday.plusDays(i.toLong())
            val x = middle + (i - 3) * step
            val y = top + (TIME_DP + 14f) * unit
            text.textSize = 16f * unit
            text.color = color
            canvas.drawText(day.dayOfWeek.getDisplayName(TextStyle.SHORT, ES).trimEnd('.'), x, y, text)
            if (day == today) {
                dot.color = accent
                canvas.drawCircle(x, y + 20f * unit, 13f * unit, dot)
                text.clearShadowLayer()
                text.color = if (Color.luminance(accent) > 0.3f) Icons.DARK else Color.WHITE
            }
            text.textSize = 17f * unit
            canvas.drawText("${day.dayOfMonth}", x, y + 26f * unit, text)
            if (day == today) shade(color)
        }
    }

    private fun near(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) < 90

    companion object {
        private fun ink(prefs: Prefs, look: Look) = ClockPart.HORA.color(prefs) ?: look.color(Tint.TEXT)
        private fun isLight(color: Int) = Color.luminance(color) > 0.2f
        fun lightText(prefs: Prefs, look: Look) = isLight(ink(prefs, look))
        private val PALE = 0xFFE6E9F4.toInt()
        private val ES = Locale("es")
        private val LONG_DATE = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)
        private val SHORT_DATE = DateTimeFormatter.ofPattern("EEEE d", ES)
        private val MONTH = DateTimeFormatter.ofPattern("'de' MMMM", ES)
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val EDGE_DP = 22f
        private const val TOP_DP = 40f
        private const val BOTTOM_DP = 150f
        private const val TIME_DP = 80f
        private const val WEEK_DP = 54f
        private const val WIDTH_DP = 310f
        private const val WEATHER_DP = 30f

        /** El bloqueo ya tiene su propio reloj. */
        fun locked(context: Context) = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

        /** Abre las alarmas del teléfono. */
        fun openAlarms(context: Context): Boolean = try {
            context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) { false }
    }
}
