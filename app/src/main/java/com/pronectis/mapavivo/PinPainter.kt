package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Location
import android.text.TextPaint
import android.text.TextUtils
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Una marca sobre el mapa: un lugar importante o, si tiene [priority], una misión. [x], [y] son píxeles
 * de pantalla. [onPlace]: la misión es en un lugar importante, que ya pone el nombre.
 */
data class Pin(
    val name: String,
    val glyph: Int,
    val color: Int,
    val lat: Double,
    val lon: Double,
    val priority: Int = 0,
    val onPlace: Boolean = false,
    val x: Float = 0f,
    val y: Float = 0f,
    /** El número del lugar o de la misión. */
    val id: Long = 0,
) {
    /** Para reconocerla al tocarla: una misión en un lugar importante abre la ficha del lugar. */
    val key get() = (if (priority > 0) "m" else "l") + id

    companion object {
        val MISSION_COLOR get() = Skin.now.button

        /** Lugares primero, para que las misiones queden dibujadas encima. */
        fun of(places: List<Place>, missions: List<Mission>): List<Pin> =
            places.map { Pin(it.name, it.kind.glyph, it.kind.color, it.lat, it.lon, id = it.id) } +
                missions.mapNotNull { m ->
                    val (lat, lon) = m.spot(places) ?: return@mapNotNull null
                    Pin(m.title, R.drawable.g_alert, MISSION_COLOR, lat, lon, m.priority, places.any { it.id == m.placeId }, id = m.id)
                }

        fun of(context: Context): List<Pin> =
            if (Prefs(context).showPlaces) of(PlaceStore.all(context), MissionStore.open(context)) else emptyList()

        /**
         * Las que importan con el mapa centrado en ([lat], [lon]): las que pueden verse y las misiones cercanas, que se marcan en
         * el borde. Un lugar lejano no: además, con el mapa inclinado su posición en pantalla puede salir mal. [heightDp]: alto del mapa.
         */
        fun around(pins: List<Pin>, lat: Double, lon: Double, zoom: Double, heightDp: Float): List<Pin> {
            // Con la inclinación máxima, arriba de todo se ve hasta dos veces y media el alto.
            val reach = 78_271.5 * cos(Math.toRadians(lat)) / 2.0.pow(zoom) * heightDp * 3
            val limit = FloatArray(1)
            return pins.filter {
                Location.distanceBetween(lat, lon, it.lat, it.lon, limit)
                limit[0] <= reach || it.priority > 0 && limit[0] <= EDGE_METERS
            }
        }

        private const val EDGE_METERS = 5_000f
    }
}

/**
 * Dibuja los lugares importantes como cuadrados oscuros con su silueta y nombre, y las misiones como una gota oscura
 * con borde rosa y sus corazones. Las misiones cercanas que quedan fuera de la pantalla se pegan al borde, más chicas,
 * señalando la dirección; los lugares se ven solo donde están. También dibuja tu posición y la tarjeta de misión.
 */
class PinPainter(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val icons = Icons(context)
    private val player = Player(context)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var starsOf: Pair<List<Mission>, LocalDate>? = null
    private var stars = 0
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tipPath = Path()
    /** Dónde quedó dibujada cada marca la última vez, para saber cuál se toca. */
    private val spots = mutableListOf<Triple<Pin, Float, Float>>()

    /** La marca que se ve en ese punto de la pantalla, o null. */
    fun pinAt(x: Float, y: Float): Pin? = spots.asReversed().minByOrNull { (_, px, py) -> hypot(px - x, py - y) }
        ?.takeIf { (_, px, py) -> hypot(px - x, py - y) < 22f * density }?.first
    private val circlePath = Path()

    private val labelStroke = textPaint(10.5f, Paint.Align.CENTER, stroke = true)
    private val labelFill = textPaint(10.5f, Paint.Align.CENTER, stroke = false)
    private val heartsStroke = textPaint(10f, Paint.Align.CENTER, stroke = true)
    private val heartsFill = textPaint(10f, Paint.Align.CENTER, stroke = false)

    private val creditStroke = textPaint(8.5f, Paint.Align.LEFT, stroke = true).apply {
        strokeWidth = 2f * density
        color = Color.argb(150, 0, 0, 0)
    }
    private val creditFill = textPaint(8.5f, Paint.Align.LEFT, stroke = false).apply { color = Color.argb(215, 255, 255, 255) }

    private val cardSmall = textPaint(11f, Paint.Align.LEFT, stroke = false)
    private val cardBig = textPaint(18f, Paint.Align.LEFT, stroke = false)
    private val cardRight = textPaint(11f, Paint.Align.RIGHT, stroke = false)
    private val cardHearts = textPaint(12f, Paint.Align.RIGHT, stroke = false)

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

    /**
     * [left], [top] y [scale] son los de la imagen del mapa sobre la pantalla; con
     * (0, 0, 1) las coordenadas de los pines son las de la propia pantalla.
     */
    fun drawPins(
        canvas: Canvas, pins: List<Pin>, left: Float, top: Float, scale: Float,
        viewW: Int, viewH: Int,
    ) {
        val side = 26f * density
        val topMargin = 60f * density // la gota se dibuja por encima de su punta
        val bottom = 30f * density
        val cx = viewW / 2f
        val cy = viewH / 2f
        spots.clear()
        for (pin in pins.take(MAX_PINS)) {
            val sx = left + pin.x * scale
            val sy = top + pin.y * scale
            if (sx.isNaN() || sy.isNaN() || sx.isInfinite() || sy.isInfinite()) continue
            val mission = pin.priority > 0
            if (!mission && (sx < -side || sx > viewW + side || sy < -side || sy > viewH + side)) continue
            val inside = sx >= side && sx <= viewW - side && sy >= topMargin && sy <= viewH - bottom
            if (inside || !mission) {
                spots += Triple(pin, sx, if (!mission) sy else sy - (if (pin.onPlace) 34f else 23f) * density)
                // Sobre un lugar importante, la gota se apoya en el punto en vez de taparlo.
                if (mission) teardrop(canvas, sx, if (pin.onPlace) sy - 11f * density else sy, 13f * density, pin)
                else blip(canvas, sx, sy, 12f * density, pin, 255)
                if (pin.onPlace) continue
                val text = shorten(pin.name.uppercase(), 18)
                val ty = sy + (if (mission) 14f else 25f) * density
                canvas.drawText(text, sx, ty, labelStroke)
                canvas.drawText(text, sx, ty, labelFill)
                val hearts = Mission.hearts(pin.priority)
                canvas.drawText(hearts, sx, ty + 12f * density, heartsStroke)
                heartsFill.color = HEART
                canvas.drawText(hearts, sx, ty + 12f * density, heartsFill)
            } else {
                val dx = sx - cx
                val dy = sy - cy
                val tx = if (dx != 0f) (cx - side) / abs(dx) else Float.MAX_VALUE
                val ty = if (dy != 0f) (cy - side) / abs(dy) else Float.MAX_VALUE
                val t = min(tx, ty)
                blip(canvas, cx + dx * t, cy + dy * t, 10f * density, pin, 210)
                spots += Triple(pin, cx + dx * t, cy + dy * t)
            }
        }
    }

    /**
     * Tu posición: halo, borde blanco y centro con el color del mundo. Con [pointing] (grados en
     * pantalla, 0 = arriba) agrega la punta que marca hacia dónde mirás.
     */
    fun drawMarker(canvas: Canvas, cx: Float, cy: Float, accent: Int, pointing: Float? = null) {
        if (pointing != null) {
            canvas.save()
            canvas.rotate(pointing, cx, cy)
            tipPath.reset()
            tipPath.moveTo(cx, cy - 21f * density)
            tipPath.lineTo(cx - 8f * density, cy - 7f * density)
            tipPath.lineTo(cx + 8f * density, cy - 7f * density)
            tipPath.close()
            fill.color = Color.WHITE
            canvas.drawPath(tipPath, fill)
            canvas.restore()
        }
        fill.color = Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawCircle(cx, cy, 22f * density, fill)
        fill.color = Color.WHITE
        canvas.drawCircle(cx, cy, 10f * density, fill)
        fill.color = accent
        canvas.drawCircle(cx, cy, 7f * density, fill)
    }

    /** Onda que sale de tu posición; [t] va de 0 a 1. */
    fun drawPing(canvas: Canvas, cx: Float, cy: Float, accent: Int, t: Float) {
        val out = 1f - (1f - t) * (1f - t)
        edge.color = accent
        edge.alpha = (190 * (1f - t)).toInt()
        edge.strokeWidth = (4f - 2.5f * t) * density
        canvas.drawCircle(cx, cy, (12f + 62f * out) * density, edge)
    }

    /** Crédito del mapa, abajo a la izquierda y por encima de la barra de navegación. */
    fun drawAttribution(canvas: Canvas, viewH: Int) {
        canvas.drawText(MapRenderer.ATTRIBUTION, 12f * density, viewH - 58f * density, creditStroke)
        canvas.drawText(MapRenderer.ATTRIBUTION, 12f * density, viewH - 58f * density, creditFill)
    }

    /**
     * Dónde empieza la tarjeta: entre el reloj y la columna de accesos, porque más abajo la tapaban los íconos del
     * inicio. Si [clock], el reloj del fondo, ocupa ese lugar, va justo debajo.
     */
    fun cardTop(viewH: Int, clock: RectF?): Float {
        val top = viewH * 0.205f
        return if (clock != null && clock.top < top + 112f * density && clock.bottom + 10f * density > top) clock.bottom + 10f * density else top
    }

    /** Marca el negocio elegido: cuatro arcos alrededor del ícono, como el cursor del mapa de GTA. */
    fun drawPicked(canvas: Canvas, x: Float, y: Float, scale: Float) {
        val r = 21f * density * scale.coerceAtLeast(0.8f)
        val arc = RectF(x - r, y - r, x + r, y + r)
        for ((color, width) in listOf(Color.argb(200, 0, 0, 0) to 6f, Color.WHITE to 3f)) {
            edge.color = color
            edge.strokeWidth = width * density
            for (side in 0 until 4) canvas.drawArc(arc, side * 90f - 27f, 54f, false, edge)
        }
    }

    /** Ficha de un negocio, en el lugar de la tarjeta de misión. Devuelve la zona que se toca. */
    fun drawShop(canvas: Canvas, shop: Shop, here: Pair<Double, Double>?, viewW: Int, top: Float): RectF {
        val card = RectF(16f * density, top, viewW - 16f * density, top + 112f * density)
        val l = card.left + 14f * density
        val r = card.right - 14f * density
        val t = card.top
        fill.color = CARD_BG
        fill.alpha = 240
        canvas.drawRect(card, fill)
        cardBig.color = Color.WHITE
        canvas.drawText(TextUtils.ellipsize(shop.title.uppercase(), TextPaint(cardBig), r - l, TextUtils.TruncateAt.END).toString(), l, t + 30f * density, cardBig)
        ShopGroup.kindOf(shop.subclass)?.let { icons.glyph(canvas, it.glyph, Color.WHITE, l + 7f * density, t + 47f * density, 14f * density) }
        cardSmall.color = Color.argb(215, 255, 255, 255)
        canvas.drawText(shop.type, l + 20f * density, t + 51f * density, cardSmall)
        MissionStore.meters(here, shop.lat to shop.lon)?.let { canvas.drawText(formatDistance(it), r, t + 51f * density, cardRight) }
        fill.color = Pin.MISSION_COLOR
        canvas.drawRoundRect(l, t + 66f * density, r, t + 100f * density, 17f * density, 17f * density, fill)
        labelFill.color = CARD_BG
        labelFill.textSize = 13f * density
        canvas.drawText("Ver en Google Maps", card.centerX(), t + 87.5f * density, labelFill)
        labelFill.color = Color.WHITE
        labelFill.textSize = 10.5f * density
        return card
    }

    /** Con una salida en curso, su tarjeta ocupa el lugar de la misión. */
    fun drawRun(canvas: Canvas, run: LiveRun, viewW: Int, top: Float) {
        val l = 16f * density
        val r = viewW - 16f * density
        val pad = 14f * density
        fill.color = CARD_BG
        fill.alpha = 235
        canvas.drawRect(l, top, r, top + 88f * density, fill)
        fill.color = MiniUi.ORANGE
        fill.alpha = 255
        canvas.drawRect(l, top, r, top + 3f * density, fill)
        cardSmall.color = MiniUi.ORANGE
        canvas.drawText(if (run.paused) "EN PAUSA" else run.kind.doing, l + pad, top + 24f * density, cardSmall)
        cardBig.color = Color.WHITE
        canvas.drawText("${Fmt.time(run.seconds())}  ·  ${Fmt.km(run.meters)} KM", l + pad, top + 50f * density, cardBig)
        cardSmall.color = Color.argb(210, 255, 255, 255)
        canvas.drawText("${Fmt.pace(run.seconds().toDouble(), run.meters)} MIN/KM", l + pad, top + 74f * density, cardSmall)
        if (run.goal > 0) canvas.drawText("META ${Fmt.goal(run.goal).uppercase()}", r - pad, top + 74f * density, cardRight)
    }

    /** La tarjeta de misión: qué sigue, dónde y a qué distancia o para cuándo. [open] ya viene ordenada. */
    fun drawCard(canvas: Canvas, open: List<Mission>, places: List<Place>, here: Pair<Double, Double>?, viewW: Int, top: Float) {
        val next = open.firstOrNull() ?: return
        val dist = MissionStore.meters(here, next.spot(places))
        val arrived = dist != null && dist <= ARRIVED_M
        val place = places.firstOrNull { it.id == next.placeId }
        val late = next.due != null && next.due < LocalDate.now()

        // Se calculan una vez por lista y por día, no en cada cuadro del fondo.
        val today = LocalDate.now()
        if (starsOf?.first !== open || starsOf?.second != today) { stars = Stars.of(open, player.rests(), today); starsOf = open to today }

        val l = 16f * density
        val r = viewW - 16f * density
        val t = top
        val h = 88f * density
        val pad = 14f * density

        fill.color = CARD_BG
        fill.alpha = 235
        canvas.drawRect(l, t, r, t + h, fill)
        fill.color = if (arrived) Color.rgb(120, 220, 120) else Pin.MISSION_COLOR
        fill.alpha = 255
        canvas.drawRect(l, t, r, t + 3f * density, fill)

        val header = when {
            arrived -> "LLEGASTE"
            late -> if (stars > 0) "ATRASADA" else "MISIÓN ATRASADA"
            next.due == LocalDate.now() -> "MISIÓN PARA HOY"
            else -> "MISIÓN"
        } + if (open.size > 1) " · 1 DE ${open.size}" else ""
        cardSmall.color = fill.color
        canvas.drawText(header, l + pad, t + 24f * density, cardSmall)
        if (stars > 0) {
            val end = l + pad + cardSmall.measureText(header)
            cardSmall.color = MiniUi.ORANGE
            canvas.drawText(Stars.text(stars), end + 8f * density, t + 24f * density, cardSmall)
        }
        cardHearts.color = HEART
        canvas.drawText("+${Pay.mission(next.priority)}  ${Mission.hearts(next.priority)}", r - pad, t + 24f * density, cardHearts)
        canvas.drawText(shorten(next.title.uppercase(), 26), l + pad, t + 50f * density, cardBig)

        // Línea fina de separación, igual que en la tarjeta de referencia.
        fill.color = Color.argb(60, 255, 255, 255)
        canvas.drawRect(l + pad, t + 60f * density, r - pad, t + 61f * density, fill)

        cardSmall.color = Color.argb(210, 255, 255, 255)
        val where = if (place != null) shorten(place.name.uppercase(), 22) else if (dist != null) "EN EL MAPA" else ""
        val date = next.due?.let { Mission.dateLabel(it) }
        val right = listOfNotNull(date, dist?.let { formatDistance(it) }).joinToString(" · ")
        if (where.isNotEmpty()) icons.glyph(canvas, place?.kind?.glyph ?: R.drawable.g_pin, place?.kind?.color ?: Pin.MISSION_COLOR,
            l + pad + 7f * density, t + 74f * density, 14f * density)
        canvas.drawText(where, l + pad + 20f * density, t + 78f * density, cardSmall)
        canvas.drawText(right, r - pad, t + 78f * density, cardRight)
    }

    /** Pin en forma de gota: la punta marca el lugar exacto y la cabeza lleva el ícono. */
    private fun teardrop(canvas: Canvas, tipX: Float, tipY: Float, r: Float, pin: Pin) {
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
        canvas.drawPath(tipPath, fill)
        edge.color = pin.color
        edge.strokeWidth = 2.5f * density
        canvas.drawPath(tipPath, edge)

        icons.glyph(canvas, pin.glyph, pin.color, cx, cy, r * 1.35f)
    }

    /** Cuadrado oscuro con la silueta: un lugar, o cualquier marca que quedó fuera de la pantalla. */
    private fun blip(canvas: Canvas, cx: Float, cy: Float, radius: Float, pin: Pin, alpha: Int) {
        icons.tile(canvas, pin.glyph, Icons.DARK, pin.color, pin.color, cx, cy, radius * 2.2f, alpha)
    }

    private fun shorten(text: String, max: Int) = if (text.length <= max) text else text.take(max - 1) + "…"

    companion object {
        fun formatDistance(m: Float): String =
            if (m < 1000f) "${m.roundToInt()} m" else "%.1f km".format(m / 1000f)

        private const val MAX_PINS = 60
        /** A menos de esta distancia, se considera que llegaste. */
        private const val ARRIVED_M = 60f
        private val PIN_DARK get() = Skin.now.pin
        private val CARD_BG get() = Skin.now.pin
        private val HEART get() = Skin.now.heart
    }
}
