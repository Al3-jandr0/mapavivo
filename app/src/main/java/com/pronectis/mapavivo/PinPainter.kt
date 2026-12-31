package com.pronectis.mapavivo

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Un lugar ya ubicado en píxeles del mapa dibujado. Se guarda junto con la imagen en caché. */
class Pin(
    val name: String,
    val kind: PlaceKind,
    val note: String,
    val priority: Int,
    val lat: Double,
    val lon: Double,
    val x: Float,
    val y: Float,
) {
    companion object {
        fun toJson(pins: List<Pin>): String {
            val arr = JSONArray()
            pins.forEach {
                arr.put(
                    JSONObject().put("n", it.name).put("k", it.kind.name).put("note", it.note)
                        .put("p", it.priority).put("la", it.lat).put("lo", it.lon)
                        .put("x", it.x.toDouble()).put("y", it.y.toDouble()),
                )
            }
            return arr.toString()
        }

        fun fromJson(raw: String?): List<Pin> {
            if (raw.isNullOrEmpty()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map {
                    val o = arr.getJSONObject(it)
                    Pin(
                        o.getString("n"), PlaceKind.fromName(o.optString("k")), o.optString("note", ""),
                        o.optInt("p", 1).coerceIn(1, 3),
                        o.getDouble("la"), o.getDouble("lo"),
                        o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

/**
 * Dibuja los lugares como pines de misión: gota oscura con el ícono adentro y el borde del color
 * de su tipo. El lugar más cercano lleva un aro blanco en el suelo. Los que quedan fuera de la
 * pantalla se pegan al borde, como blips chicos que señalan la dirección. Además dibuja la
 * tarjeta de misión con el objetivo del lugar más cercano y la distancia.
 */
class PinPainter(private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val tipPath = Path()
    private val circlePath = Path()

    private val labelStroke = textPaint(10.5f, Paint.Align.CENTER, stroke = true)
    private val labelFill = textPaint(10.5f, Paint.Align.CENTER, stroke = false)
    private val heartsStroke = textPaint(10f, Paint.Align.CENTER, stroke = true)
    private val heartsFill = textPaint(10f, Paint.Align.CENTER, stroke = false).apply { color = HEART }

    private val creditStroke = textPaint(8.5f, Paint.Align.LEFT, stroke = true).apply {
        strokeWidth = 2f * density
        color = Color.argb(150, 0, 0, 0)
    }
    private val creditFill = textPaint(8.5f, Paint.Align.LEFT, stroke = false).apply { color = Color.argb(215, 255, 255, 255) }

    private val cardSmall = textPaint(11f, Paint.Align.LEFT, stroke = false)
    private val cardBig = textPaint(18f, Paint.Align.LEFT, stroke = false)
    private val cardRight = textPaint(11f, Paint.Align.RIGHT, stroke = false)
    private val cardHearts = textPaint(12f, Paint.Align.RIGHT, stroke = false).apply { color = HEART }

    private fun textPaint(sizeDp: Float, align: Paint.Align, stroke: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sizeDp * density
        textAlign = align
        typeface = Typeface.DEFAULT_BOLD
        if (stroke) {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f * density
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(220, 0, 0, 0)
        } else {
            color = Color.WHITE
        }
    }

    /** El lugar más cercano a (lat, lon), o null si no hay lugares. */
    fun nearest(pins: List<Pin>, lat: Double, lon: Double): Pin? = pins.minByOrNull { meters(lat, lon, it) }

    /**
     * [left], [top] y [scale] son los de la imagen del mapa sobre la pantalla; con
     * (0, 0, 1) las coordenadas de los pines son las de la propia pantalla.
     * [highlight] es el pin que lleva el aro blanco (el más cercano).
     */
    fun drawPins(
        canvas: Canvas, pins: List<Pin>, left: Float, top: Float, scale: Float,
        viewW: Int, viewH: Int, highlight: Pin? = null,
    ) {
        val side = 26f * density
        val topMargin = 60f * density // la gota se dibuja por encima de su punta
        val bottom = 30f * density
        val cx = viewW / 2f
        val cy = viewH / 2f
        for (pin in pins.take(MAX_PINS)) {
            val sx = left + pin.x * scale
            val sy = top + pin.y * scale
            if (sx.isNaN() || sy.isNaN() || sx.isInfinite() || sy.isInfinite()) continue
            val inside = sx >= side && sx <= viewW - side && sy >= topMargin && sy <= viewH - bottom
            if (inside) {
                teardrop(canvas, sx, sy, 13f * density, pin.kind, 255, pin === highlight)
                val text = shorten(pin.name.uppercase(), 18)
                val ty = sy + 14f * density
                canvas.drawText(text, sx, ty, labelStroke)
                canvas.drawText(text, sx, ty, labelFill)
                val hearts = "♥".repeat(pin.priority)
                canvas.drawText(hearts, sx, ty + 12f * density, heartsStroke)
                canvas.drawText(hearts, sx, ty + 12f * density, heartsFill)
            } else {
                val dx = sx - cx
                val dy = sy - cy
                val tx = if (dx != 0f) (cx - side) / abs(dx) else Float.MAX_VALUE
                val ty = if (dy != 0f) (cy - side) / abs(dy) else Float.MAX_VALUE
                val t = min(tx, ty)
                blip(canvas, cx + dx * t, cy + dy * t, 10f * density, pin.kind)
            }
        }
    }

    /** Tu posición: halo, borde blanco y centro con el color del mundo. */
    fun drawMarker(canvas: Canvas, cx: Float, cy: Float, accent: Int) {
        fill.color = Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawCircle(cx, cy, 22f * density, fill)
        fill.color = Color.WHITE
        canvas.drawCircle(cx, cy, 10f * density, fill)
        fill.color = accent
        canvas.drawCircle(cx, cy, 7f * density, fill)
    }

    /** Crédito del mapa, abajo a la izquierda y por encima de la barra de navegación. */
    fun drawAttribution(canvas: Canvas, viewH: Int) {
        canvas.drawText(MapRenderer.ATTRIBUTION, 12f * density, viewH - 58f * density, creditStroke)
        canvas.drawText(MapRenderer.ATTRIBUTION, 12f * density, viewH - 58f * density, creditFill)
    }

    /**
     * La tarjeta de misión: lugar más cercano, su objetivo, prioridad y distancia.
     * A menos de [ARRIVED_M] metros dice "OBJETIVO CUMPLIDO".
     */
    fun drawCard(canvas: Canvas, pins: List<Pin>, lat: Double, lon: Double, accent: Int, viewW: Int, viewH: Int) {
        val near = nearest(pins, lat, lon) ?: return
        val dist = meters(lat, lon, near)
        val arrived = dist <= ARRIVED_M

        val l = 16f * density
        val r = viewW - 16f * density
        val t = viewH * 0.74f
        val h = 88f * density
        val pad = 14f * density

        fill.color = CARD_BG
        fill.alpha = 235
        canvas.drawRect(l, t, r, t + h, fill)
        fill.color = if (arrived) Color.rgb(120, 220, 120) else accent
        fill.alpha = 255
        canvas.drawRect(l, t, r, t + 3f * density, fill)

        val header = if (arrived) "OBJETIVO CUMPLIDO ✓" else if (near.note.isNotEmpty()) "NUEVA MISIÓN" else "LUGAR MÁS CERCA"
        cardSmall.color = fill.color
        canvas.drawText(header, l + pad, t + 24f * density, cardSmall)
        canvas.drawText("♥".repeat(near.priority), r - pad, t + 24f * density, cardHearts)

        val title = shorten((if (near.note.isNotEmpty() && !arrived) near.note else near.name).uppercase(), 26)
        canvas.drawText(title, l + pad, t + 50f * density, cardBig)

        // Línea fina de separación, igual que en la tarjeta de referencia.
        fill.color = Color.argb(60, 255, 255, 255)
        canvas.drawRect(l + pad, t + 60f * density, r - pad, t + 61f * density, fill)

        cardSmall.color = Color.argb(210, 255, 255, 255)
        canvas.drawText("${near.kind.icon}  ${shorten(near.name.uppercase(), 22)}", l + pad, t + 78f * density, cardSmall)
        canvas.drawText(formatDistance(dist), r - pad, t + 78f * density, cardRight)
    }

    /** Pin en forma de gota: la punta marca el lugar exacto y la cabeza lleva el ícono. */
    private fun teardrop(canvas: Canvas, tipX: Float, tipY: Float, r: Float, kind: PlaceKind, alpha: Int, highlighted: Boolean) {
        if (highlighted) {
            ring.color = Color.WHITE
            ring.alpha = 220
            ring.strokeWidth = 2f * density
            canvas.drawCircle(tipX, tipY, r * 1.1f, ring)
        }
        val cx = tipX
        val cy = tipY - r * 1.75f
        val a = Math.toRadians(40.0)
        val dx = (r * sin(a)).toFloat()
        val dy = (r * cos(a)).toFloat()
        tipPath.reset()
        tipPath.moveTo(tipX, tipY)
        tipPath.lineTo(cx - dx, cy + dy)
        tipPath.lineTo(cx + dx, cy + dy)
        tipPath.close()
        circlePath.reset()
        circlePath.addCircle(cx, cy, r, Path.Direction.CW)
        // La unión evita que se dibuje el lado del triángulo que queda dentro de la cabeza.
        tipPath.op(circlePath, Path.Op.UNION)

        fill.color = PIN_DARK
        fill.alpha = alpha
        canvas.drawPath(tipPath, fill)
        edge.color = kind.color
        edge.alpha = alpha
        edge.strokeWidth = 2.5f * density
        canvas.drawPath(tipPath, edge)

        icon.textSize = r * 1.05f
        icon.alpha = alpha
        val fm = icon.fontMetrics
        canvas.drawText(kind.icon, cx, cy - (fm.ascent + fm.descent) / 2f, icon)
    }

    /** Punto de radar para los lugares que están fuera de la pantalla. */
    private fun blip(canvas: Canvas, cx: Float, cy: Float, radius: Float, kind: PlaceKind) {
        fill.color = kind.color
        fill.alpha = 210
        canvas.drawCircle(cx, cy, radius, fill)
        ring.color = Color.WHITE
        ring.alpha = 210
        ring.strokeWidth = 2f * density
        canvas.drawCircle(cx, cy, radius, ring)
        icon.textSize = radius * 1.1f
        icon.alpha = 210
        val fm = icon.fontMetrics
        canvas.drawText(kind.icon, cx, cy - (fm.ascent + fm.descent) / 2f, icon)
    }

    private fun shorten(text: String, max: Int) = if (text.length <= max) text else text.take(max - 1) + "…"

    private fun meters(lat: Double, lon: Double, pin: Pin): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat, lon, pin.lat, pin.lon, out)
        return out[0]
    }

    private fun formatDistance(m: Float): String =
        if (m < 1000f) "${m.roundToInt()} m" else "%.1f km".format(m / 1000f)

    companion object {
        private const val MAX_PINS = 40
        /** A menos de esta distancia, el objetivo se da por cumplido. */
        private const val ARRIVED_M = 60f
        private val PIN_DARK = 0xFF1B2038.toInt()
        private val CARD_BG = 0xFF1B2038.toInt()
        private val HEART = 0xFFFF5EA8.toInt()
    }
}
