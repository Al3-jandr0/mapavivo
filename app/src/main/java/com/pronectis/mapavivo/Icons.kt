package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ImageSpan
import kotlin.math.roundToInt

/**
 * Íconos del mapa: una silueta dentro de un cuadrado redondeado con borde oscuro, como en el mapa de GTA.
 * Los negocios llevan silueta negra sobre color claro; lo tuyo, silueta de color sobre fondo oscuro.
 */
class Icons(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val glyphs = HashMap<Int, Drawable>()

    /** Solo la silueta, centrada en ([cx], [cy]). */
    fun glyph(canvas: Canvas, res: Int, color: Int, cx: Float, cy: Float, size: Float, alpha: Int = 255) {
        val drawable = glyphs.getOrPut(res) { context.getDrawable(res)!!.mutate() }
        val half = size / 2f
        drawable.setTint(color)
        drawable.alpha = alpha
        drawable.setBounds((cx - half).roundToInt(), (cy - half).roundToInt(), (cx + half).roundToInt(), (cy + half).roundToInt())
        drawable.draw(canvas)
    }

    /** Cuadrado completo, de [size] píxeles de lado contando el borde. */
    fun tile(canvas: Canvas, res: Int, back: Int, front: Int, edge: Int, cx: Float, cy: Float, size: Float, alpha: Int = 255) {
        val half = size / 2f
        val line = size * 0.065f
        box.set(cx - half, cy - half, cx + half, cy + half)
        paint.color = edge
        paint.alpha = alpha
        canvas.drawRoundRect(box, size * 0.27f, size * 0.27f, paint)
        box.inset(line, line)
        paint.color = back
        paint.alpha = alpha
        canvas.drawRoundRect(box, size * 0.21f, size * 0.21f, paint)
        glyph(canvas, res, front, cx, cy, size * 0.7f, alpha)
    }

    fun shop(kind: ShopKind, sizeDp: Float, world: World = World.LEONIDA_MISIONES): Bitmap = bitmap(sizeDp) { canvas, size ->
        tile(canvas, kind.glyph, world.shopColor(kind.color), INK, INK, size / 2f, size / 2f, size)
    }

    fun mine(glyph: Int, color: Int, sizeDp: Float): Bitmap = bitmap(sizeDp) { canvas, size ->
        tile(canvas, glyph, DARK, color, color, size / 2f, size / 2f, size)
    }

    private fun bitmap(sizeDp: Float, draw: (Canvas, Float) -> Unit): Bitmap {
        val size = (sizeDp * density).roundToInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.density = context.resources.displayMetrics.densityDpi
        draw(Canvas(bitmap), size.toFloat())
        return bitmap
    }

    companion object {
        val INK = 0xFF141418.toInt()
        val DARK = 0xFF1B2038.toInt()

        /** Texto con el ícono adelante, para las listas y opciones. */
        fun label(context: Context, icon: Bitmap, text: String): CharSequence {
            val drawable = BitmapDrawable(context.resources, icon).apply { setBounds(0, 0, icon.width, icon.height) }
            return SpannableStringBuilder("\u00A0  $text").apply {
                setSpan(CenteredImage(drawable), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        fun label(context: Context, place: Place) = label(context, place.kind, place.name)
        fun label(context: Context, kind: PlaceKind, text: String) =
            label(context, Icons(context).mine(kind.glyph, kind.color, 24f), text)
    }

    /** Imagen alineada al medio del renglón (ALIGN_CENTER de Android recién existe desde la versión 10). */
    private class CenteredImage(drawable: Drawable) : ImageSpan(drawable) {
        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val height = drawable.bounds.height()
            if (fm != null) {
                val text = paint.fontMetricsInt
                val middle = (text.ascent + text.descent) / 2
                fm.ascent = minOf(text.ascent, middle - height / 2)
                fm.descent = maxOf(text.descent, middle + height / 2)
                fm.top = fm.ascent
                fm.bottom = fm.descent
            }
            return drawable.bounds.width()
        }

        override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val fm = paint.fontMetricsInt
            canvas.save()
            canvas.translate(x, y + (fm.ascent + fm.descent) / 2f - drawable.bounds.height() / 2f)
            drawable.draw(canvas)
            canvas.restore()
        }
    }
}
