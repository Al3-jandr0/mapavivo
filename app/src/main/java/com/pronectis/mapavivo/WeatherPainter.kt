package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import org.maplibre.android.maps.MapView
import java.util.Random
import kotlin.math.sin

/**
 * Nubes, lluvia, nieve, neblina y relámpagos sobre el mapa, con los colores de la paleta. Todo sale del tiempo que pasó:
 * no guarda nada de un cuadro al otro. Se mueve un rato al aparecer y después queda solo el color del cielo, para no gastar batería.
 */
class WeatherPainter(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val shade = Paint()
    private val blob = Paint()
    private val drop = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val seeds = Random(11).let { r -> FloatArray(DROPS * 3) { r.nextFloat() } }
    private val lines = FloatArray(DROPS * 4)
    private var blobColor = 0
    private var air: Bitmap? = null
    private val whole = Rect()
    private val stretch = Paint(Paint.FILTER_BITMAP_FLAG)

    /** [ms]: desde que apareció el mapa. [moving]: si se dibuja lo que cae. */
    fun draw(canvas: Canvas, look: Look, sky: Sky, amount: Float, strength: Float, ms: Long, moving: Boolean, w: Int, h: Int) {
        if (sky == Sky.DESPEJADO || w == 0) return
        val ground = look.color(Tint.GROUND)
        val dark = Skin.mix(ground, Color.BLACK, 0.62f)
        val pale = Skin.mix(ground, light(look), 0.6f)
        val t = minOf(ms, SHOW_MS + FADE_MS) / 1000f
        val veil = when (sky) {
            Sky.ALGO_NUBLADO -> 0f
            Sky.NUBLADO -> 0.2f
            Sky.LLOVIZNA -> 0.24f
            Sky.LLUVIA -> 0.36f
            Sky.TORMENTA -> 0.5f
            Sky.NEBLINA -> 0.3f
            else -> 0.14f
        }
        val whitish = sky == Sky.NEBLINA || sky == Sky.NIEVE
        clouds(canvas, if (whitish) pale else dark, veil * strength, (if (sky == Sky.NEBLINA) 0.6f else if (sky == Sky.ALGO_NUBLADO) 0.42f else 0.36f) * strength, t, w, h)
        if (!moving) return
        val fade = (1f - (ms - SHOW_MS) / FADE_MS.toFloat()).coerceIn(0f, 1f) * minOf(1f, ms / 600f)
        if (fade <= 0f) return
        if (sky == Sky.NIEVE) snow(canvas, look, amount, strength * fade, t, w, h)
        else if (amount > 0) rain(canvas, look, amount, strength * fade, t, w, h)
        if (sky == Sky.TORMENTA) {
            // Un destello suave cada tanto, nunca seguidos.
            val at = ms % FLASH_EVERY - FLASH_AT
            if (at in 0 until FLASH_MS) { shade.color = Skin.fade(light(look), alpha(0.3f * strength * fade * (1f - at / FLASH_MS.toFloat()))); canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), shade) }
        }
    }

    /** El claro de la paleta: en las verdes, la lluvia es verde. */
    private fun light(look: Look) = look.color(Tint.TEXT).let { if (Color.luminance(it) > 0.35f) it else Color.WHITE }
    private fun alpha(part: Float) = (part * 255).toInt().coerceIn(0, 255)

    /** El color del cielo y unas sombras grandes que cruzan despacio. Se pintan en una imagen chiquita que se estira: así cuesta un solo dibujo por cuadro. */
    private fun clouds(canvas: Canvas, color: Int, veil: Float, strength: Float, t: Float, w: Int, h: Int) {
        val small = air?.takeIf { it.width == w / SMALL + 1 && it.height == h / SMALL + 1 } ?: Bitmap.createBitmap(w / SMALL + 1, h / SMALL + 1, Bitmap.Config.ARGB_8888).also { air = it }
        val on = Canvas(small)
        on.drawColor(Skin.fade(color, alpha(veil)), PorterDuff.Mode.SRC)
        if (color != blobColor) { blobColor = color; blob.shader = RadialGradient(0f, 0f, 1f, intArrayOf(color, Skin.fade(color, 0x90), Skin.fade(color, 0)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP) }
        blob.alpha = alpha(strength)
        for (i in 0 until CLOUDS) {
            val r = w * (0.45f + 0.2f * seeds[i])
            val span = w + 2 * r
            val x = (seeds[i + CLOUDS] * span + t * (10f + 8f * seeds[i + 2 * CLOUDS]) * density) % span - r
            val y = h * (i + 0.5f) / CLOUDS
            on.save()
            on.scale(1f / SMALL, 1f / SMALL)
            on.translate(x, y)
            on.scale(r, r * 0.55f)
            on.drawCircle(0f, 0f, 1f, blob)
            on.restore()
        }
        whole.set(0, 0, w, h)
        canvas.drawBitmap(small, null, whole, stretch)
    }

    private fun rain(canvas: Canvas, look: Look, amount: Float, strength: Float, t: Float, w: Int, h: Int) {
        val count = (DROPS * amount).toInt()
        // Las de adelante, más largas, rápidas y marcadas.
        for (layer in 0..1) {
            val from = if (layer == 0) 0 else count * 3 / 5
            val to = if (layer == 0) count * 3 / 5 else count
            val length = (if (layer == 0) 13f else 22f) * density
            val fall = (if (layer == 0) 620f else 900f) * density
            drop.color = Skin.fade(light(look), alpha((if (layer == 0) 0.38f else 0.62f) * (0.45f + 0.55f * strength) * minOf(1f, strength * 2.5f)))
            drop.strokeWidth = (if (layer == 0) 1f else 1.6f) * density
            var n = 0
            for (i in from until to) {
                val span = h + length
                val y = (seeds[i * 3] * span + t * fall * (0.85f + 0.3f * seeds[i * 3 + 1])) % span - length
                // Cae un poco de costado; empieza más a la derecha para cubrir todo el ancho.
                val x = seeds[i * 3 + 2] * (w + h * SLANT) - y * SLANT
                lines[n++] = x; lines[n++] = y; lines[n++] = x - length * SLANT; lines[n++] = y + length
            }
            canvas.drawLines(lines, 0, n, drop)
        }
    }

    private fun snow(canvas: Canvas, look: Look, amount: Float, strength: Float, t: Float, w: Int, h: Int) {
        drop.color = Skin.fade(light(look), alpha(0.85f * minOf(1f, strength * 1.6f)))
        for (i in 0 until (DROPS * amount * 0.8f).toInt()) {
            val r = (1.2f + 2.2f * seeds[i * 3 + 1]) * density
            val span = h + 2 * r
            val y = (seeds[i * 3] * span + t * (38f + 40f * seeds[i * 3 + 1]) * density) % span - r
            val x = seeds[i * 3 + 2] * w + sin(t * 0.9f + i) * 9f * density
            canvas.drawCircle(x, y, r, drop)
        }
    }

    companion object {
        private const val DROPS = 190
        private const val CLOUDS = 5
        private const val SMALL = 16
        private const val SLANT = 0.16f
        /** Cuánto se mueve cada vez que aparece el mapa. */
        const val SHOW_MS = 20_000L
        const val FADE_MS = 2_000L
        const val FRAME_MS = 33L
        private const val FLASH_EVERY = 8_000L
        private const val FLASH_AT = 2_500L
        private const val FLASH_MS = 320L

        /** Con las animaciones apagadas en el teléfono, queda solo el color del cielo. */
        fun moves() = android.animation.ValueAnimator.areAnimatorsEnabled()

        /** Qué cielo va en el mapa y cuánto cae; null si no va ninguno. */
        fun sky(context: Context, prefs: Prefs): Pair<Sky, Float>? {
            Weather.preview?.let { return it to when (it) { Sky.LLOVIZNA -> 0.32f; Sky.LLUVIA, Sky.NIEVE -> 0.75f; Sky.TORMENTA -> 1f; else -> 0f } }
            if (!prefs.weatherMap) return null
            return Weather.now(context, prefs)?.let { it.sky to Sky.amount(it.code) }?.takeIf { it.first != Sky.DESPEJADO }
        }
    }
}

/** El cielo sobre un mapa en movimiento. No recibe toques. */
class WeatherView(context: Context) : View(context) {
    private val prefs = Prefs(context)
    private val painter = WeatherPainter(context)
    private var look = Look.of(context, prefs.world)
    private var since = 0L
    private var on = false
    /** El mapa ya se dibujó: recién ahí empieza a caer algo, para no demorarlo. */
    private var ready = false

    /** Empieza de nuevo: al volver a la pantalla o al cambiar el cielo. */
    fun start() { on = true; since = SystemClock.uptimeMillis(); look = Look.of(context, prefs.world); invalidate() }
    fun stop() { on = false }

    /** Espera a que [map] termine de aparecer. */
    fun after(map: MapView) {
        map.addOnDidBecomeIdleListener { begin() }
        postDelayed(::begin, WAIT_MS)
    }

    private fun begin() { if (!ready) { ready = true; if (on) start() } }

    override fun onDraw(canvas: Canvas) {
        val (sky, amount) = WeatherPainter.sky(context, prefs) ?: return
        val still = !ready || !WeatherPainter.moves()
        val ms = if (still) 0 else SystemClock.uptimeMillis() - since
        painter.draw(canvas, look, sky, amount, prefs.weatherForce, ms, !still, width, height)
        if (on && !still && sky != Sky.DESPEJADO && ms < WeatherPainter.SHOW_MS + WeatherPainter.FADE_MS) postInvalidateDelayed(WeatherPainter.FRAME_MS)
    }

    private companion object { const val WAIT_MS = 10_000L }
}
