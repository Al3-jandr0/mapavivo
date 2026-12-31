package com.pronectis.mapavivo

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
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Reloj del inicio: la hora grande y la semana con el día de hoy marcado, con los colores del mapa. */
class ClockPainter(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val face: Typeface = try {
        Typeface.createFromAsset(context.assets, "fonts/BarlowCondensed-Bold.ttf")
    } catch (_: RuntimeException) { Typeface.DEFAULT_BOLD }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val veil = Paint()

    /** Dónde va el reloj con los ajustes de ahora. Sirve también para que la tarjeta de misión no se le encime. */
    fun area(prefs: Prefs, viewW: Int, viewH: Int): RectF {
        val unit = density * prefs.clockSize
        val height = (if (prefs.clockWeek) TIME_DP + WEEK_DP else TIME_DP) * unit
        val top = TOP_DP * density + (viewH - (TOP_DP + BOTTOM_DP) * density - height).coerceAtLeast(0f) * prefs.clockPlace
        val half = (WIDTH_DP * unit).coerceAtMost(viewW.toFloat()) / 2f
        return RectF(viewW / 2f - half, top, viewW / 2f + half, top + height)
    }

    fun draw(canvas: Canvas, prefs: Prefs, look: Look, viewW: Int, viewH: Int) {
        val area = area(prefs, viewW, viewH)
        val unit = density * prefs.clockSize
        val color = look.color(Tint.TEXT)
        val accent = look.color(Tint.ME)
        // Un velo del color del suelo, para que los íconos del mapa no se mezclen con los números.
        val ground = look.color(Tint.GROUND) and 0xFFFFFF
        val from = area.top - 40f * density
        val to = area.bottom + 24f * density
        veil.shader = LinearGradient(0f, from, 0f, to, intArrayOf(ground, ground or (0xB8 shl 24), ground or (0xB8 shl 24), ground),
            floatArrayOf(0f, 0.3f, 0.8f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, from, viewW.toFloat(), to, veil)
        // La sombra separa la hora del mapa, sea claro u oscuro.
        text.setShadowLayer(7f * density, 0f, 1.5f * density, if (Color.luminance(color) > 0.4f) Color.argb(190, 0, 0, 0) else Color.argb(210, 255, 255, 255))
        text.color = color
        text.textSize = 92f * unit
        val time = LocalTime.now()
        val hour = if (DateFormat.is24HourFormat(context)) "%02d".format(Locale.ROOT, time.hour) else "${(time.hour + 11) % 12 + 1}"
        canvas.drawText("$hour:%02d".format(Locale.ROOT, time.minute), area.centerX(), area.top + 72f * unit, text)
        if (!prefs.clockWeek) return

        val today = LocalDate.now()
        val monday = today.minusDays(today.dayOfWeek.value - 1L)
        val step = 44f * unit
        for (i in 0 until 7) {
            val day = monday.plusDays(i.toLong())
            val x = area.centerX() + (i - 3) * step
            val y = area.top + (TIME_DP + 14f) * unit
            text.textSize = 16f * unit
            text.color = color
            canvas.drawText(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale("es")).trimEnd('.'), x, y, text)
            if (day == today) {
                dot.color = accent
                canvas.drawCircle(x, y + 20f * unit, 13f * unit, dot)
                text.clearShadowLayer()
                text.color = if (Color.luminance(accent) > 0.3f) Icons.DARK else Color.WHITE
            }
            text.textSize = 17f * unit
            canvas.drawText("${day.dayOfMonth}", x, y + 26f * unit, text)
            if (day == today) text.setShadowLayer(7f * density, 0f, 1.5f * density, if (Color.luminance(color) > 0.4f) Color.argb(190, 0, 0, 0) else Color.argb(210, 255, 255, 255))
        }
    }

    companion object {
        private const val TOP_DP = 40f
        private const val BOTTOM_DP = 150f
        private const val TIME_DP = 80f
        private const val WEEK_DP = 54f
        private const val WIDTH_DP = 310f

        /** El bloqueo ya tiene su propio reloj. */
        fun locked(context: Context) = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

        /** Abre las alarmas del teléfono. */
        fun openAlarms(context: Context): Boolean = try {
            context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) { false }
    }
}
