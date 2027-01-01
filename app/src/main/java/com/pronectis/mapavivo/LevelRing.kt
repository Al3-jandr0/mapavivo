package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** El anillo de una estadística, como en el teléfono del juego: el dibujo en el medio y alrededor lo que se avanzó hacia el nivel que sigue. */
class LevelRing(context: Context, glyph: Int, private val part: Float, private val color: Int) : View(context) {
    private val icon = context.getDrawable(glyph)!!.mutate().apply { setTint(android.graphics.Color.WHITE) }
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onDraw(canvas: Canvas) {
        val side = minOf(width, height).toFloat()
        val thick = side * 0.1f
        val edge = thick / 2 + side * 0.03f
        pen.strokeWidth = thick
        pen.color = 0xFF565B8E.toInt()
        canvas.drawArc(edge, edge, side - edge, side - edge, 0f, 360f, false, pen)
        val sweep = 360 * part.coerceIn(0f, 1f)
        pen.color = color
        canvas.drawArc(edge, edge, side - edge, side - edge, -90f, sweep, false, pen)
        // La marca blanca al final del arco.
        pen.color = android.graphics.Color.WHITE
        pen.strokeWidth = thick * 1.35f
        canvas.drawArc(edge, edge, side - edge, side - edge, -90 + sweep - 3, 6f, false, pen)
        val pad = (side * 0.32f).toInt()
        icon.setBounds(pad, pad, side.toInt() - pad, side.toInt() - pad)
        icon.draw(canvas)
    }
}
