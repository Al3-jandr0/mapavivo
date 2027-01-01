package com.pronectis.mapavivo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** Lo común de los gráficos: una sola serie en el color de la paleta, y tocar muestra el dato. [back]: el fondo sobre el que va. */
abstract class Chart(context: Context, protected val back: Int) : View(context) {
    protected val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.density * resources.configuration.fontScale.coerceAtMost(1.3f)
    protected val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND; strokeWidth = 2 * dp }
    protected val grid = Paint().apply { strokeWidth = 1f; color = Skin.now.track }
    protected val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * sp; color = MiniUi.SUB }
    protected val strong = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * sp; color = Color.WHITE; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    protected var chosen = -1

    protected abstract fun nearest(x: Float): Int

    @SuppressLint("ClickableViewAccessibility") // No hace nada al tocar: solo muestra el dato, que también está en la lista de abajo.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || event.action == MotionEvent.ACTION_CANCEL) return false
        val at = nearest(event.x)
        if (at != chosen) { chosen = at; invalidate() }
        return true
    }

    /** Texto centrado en [x], sin salirse de los bordes. */
    protected fun centered(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint) {
        val wide = paint.measureText(text)
        canvas.drawText(text, (x - wide / 2).coerceIn(0f, (width - wide).coerceAtLeast(0f)), y, paint)
    }

    companion object { val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale("es", "AR")) }
}

/** Barras, una por semana. La última es la que está en curso. */
class BarChart(context: Context, private val values: List<Float>, private val labels: List<String>, back: Int, private val say: (Float) -> String) : Chart(context, back) {
    private val bar = Path()

    init { chosen = values.lastIndex; contentDescription = labels.zip(values).joinToString { (label, value) -> "$label: ${say(value)}" } }

    override fun nearest(x: Float) = (x / width * values.size).toInt().coerceIn(values.indices)

    override fun onDraw(canvas: Canvas) {
        val floor = height - 20 * dp
        val top = 24 * dp
        val most = values.max().takeIf { it > 0 } ?: 1f
        val step = width / values.size.toFloat()
        val half = minOf(step * 0.3f, 12 * dp)
        canvas.drawLine(0f, floor, width.toFloat(), floor, grid)
        values.forEachIndexed { i, value ->
            val x = step * (i + 0.5f)
            val y = floor - (floor - top) * value / most
            if (value > 0) {
                val round = minOf(4 * dp, floor - y)
                bar.reset()
                bar.addRoundRect(x - half, y, x + half, floor, floatArrayOf(round, round, round, round, 0f, 0f, 0f, 0f), Path.Direction.CW)
                fill.color = if (i == chosen) MiniUi.PINK else Skin.mix(MiniUi.PINK, back, 0.45f)
                canvas.drawPath(bar, fill)
            }
            if (i == chosen) centered(canvas, say(value), x, y - 7 * dp, strong)
            small.color = if (i == chosen) Color.WHITE else MiniUi.SUB
            centered(canvas, labels[i], x, height - 5 * dp, small)
        }
    }
}

/** Cómo fue cambiando un dato. [plain]: solo la línea, para un renglón de una lista. */
class LineChart(context: Context, private val points: List<Pair<LocalDate, Float>>, back: Int, private val plain: Boolean = false, private val say: (Float) -> String = { "" }) : Chart(context, back) {
    private val path = Path()
    private val from = points.first().first
    private val days = ChronoUnit.DAYS.between(from, points.last().first).coerceAtLeast(1)
    private val low = points.minOf { it.second }
    private val high = points.maxOf { it.second }
    private val xs = FloatArray(points.size)

    init {
        chosen = points.lastIndex
        isEnabled = !plain
        if (plain) importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        else contentDescription = points.joinToString { (day, value) -> "${day.format(DAY)}: ${say(value)}" }
    }

    override fun nearest(x: Float) = xs.indices.minByOrNull { abs(xs[it] - x) } ?: 0

    override fun onDraw(canvas: Canvas) {
        val side = (if (plain) 4 else 8) * dp
        val top = (if (plain) 4 else 30) * dp
        val floor = height - (if (plain) 4 else 24) * dp
        // Sin cambios, la línea va al medio.
        fun y(value: Float) = if (high == low) (top + floor) / 2 else floor - (floor - top) * (value - low) / (high - low)
        if (!plain) {
            (if (high == low) listOf(low) else listOf(low, high)).forEach { value -> canvas.drawLine(0f, y(value), width.toFloat(), y(value), grid) }
            if (chosen != 0) small.let { it.color = MiniUi.SUB; canvas.drawText(from.format(DAY), 0f, height - 5 * dp, it) }
            val end = points.last().first.format(DAY)
            if (chosen != points.lastIndex) canvas.drawText(end, width - small.measureText(end), height - 5 * dp, small)
        }
        path.reset()
        points.forEachIndexed { i, (day, value) ->
            xs[i] = side + (width - 2 * side) * ChronoUnit.DAYS.between(from, day) / days
            if (i == 0) path.moveTo(xs[i], y(value)) else path.lineTo(xs[i], y(value))
        }
        line.color = MiniUi.PINK
        canvas.drawPath(path, line)
        fun dot(i: Int, radius: Float) {
            fill.color = back
            canvas.drawCircle(xs[i], y(points[i].second), radius + 2 * dp, fill)
            fill.color = MiniUi.PINK
            canvas.drawCircle(xs[i], y(points[i].second), radius, fill)
        }
        if (plain) { dot(points.lastIndex, 2.5f * dp); return }
        if (points.size <= FEW) points.indices.forEach { dot(it, 4 * dp) }
        val (day, value) = points[chosen]
        val x = xs[chosen]
        canvas.drawLine(x, top, x, floor, grid)
        dot(chosen, 5 * dp)
        centered(canvas, say(value), x, 14 * dp, strong)
        small.color = Color.WHITE
        // La fecha elegida tapa las de las puntas si cae encima.
        val text = day.format(DAY)
        fill.color = back
        val wide = small.measureText(text)
        val left = (x - wide / 2).coerceIn(0f, width - wide)
        canvas.drawRect(left - 6 * dp, height - 18 * dp, left + wide + 6 * dp, height.toFloat(), fill)
        canvas.drawText(text, left, height - 5 * dp, small)
    }

    private companion object { const val FEW = 24 }
}
