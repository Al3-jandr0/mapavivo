package com.pronectis.mapavivo

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Un paso del recorrido. [target] es lo que se ilumina, medido en la pantalla; null no ilumina nada. [before] prepara lo que haga falta ver. */
class TourStep(val glyph: Int, val title: String, val text: String, val target: () -> RectF? = { null }, val before: () -> Unit = {})

/** El recorrido: oscurece la pantalla, deja a la vista una parte y cuenta para qué sirve. Mientras está, lo de abajo no se toca. */
@SuppressLint("ViewConstructor")
class Tour(activity: Activity, private val steps: List<TourStep>, private val closed: () -> Unit) : FrameLayout(activity) {
    private var at = 0
    private var spot: RectF? = null
    private val bubble = MiniUi.column(activity)
    private val shade = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var top = 0
    private var bottom = 0
    private fun dp(value: Int) = Ui.dp(context, value)

    /** Lo iluminado puede moverse: llegan las apps, se abre el cajón. */
    private val follow = ViewTreeObserver.OnPreDrawListener {
        val next = steps[at].target()
        if (next != spot) { spot = next; requestLayout(); invalidate() }
        true
    }

    init {
        setWillNotDraw(false)
        isClickable = true
        addView(bubble, LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP).apply { marginStart = dp(16); marginEnd = dp(16) })
        show(0)
    }

    fun room(top: Int, bottom: Int) { this.top = top; this.bottom = bottom; requestLayout() }

    /** Vuelve a preparar el paso: al salir y volver, el cajón se cierra. */
    fun again() = show(at)

    private fun show(step: Int) {
        at = step
        val now = steps[at]
        now.before()
        spot = now.target()
        bubble.removeAllViews()
        bubble.background = Ui.rounded(Ui.SHEET, dp(20).toFloat())
        bubble.setPadding(dp(16), dp(16), dp(16), dp(12))
        bubble.isClickable = true
        bubble.addView(MiniUi.row(context).apply {
            addView(MiniUi.square(context, now.glyph, 40).apply { background = Ui.rounded(Ui.PINK, dp(12).toFloat()); setColorFilter(Ui.DARK) }, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(Ui.text(context, now.title, 19f, bold = true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
            addView(Ui.text(context, "${at + 1} de ${steps.size}", 13f, Ui.MUTED))
        })
        bubble.addView(Ui.text(context, now.text, 15f), MiniUi.below(context, 12))
        val last = at == steps.size - 1
        fun button(label: String, main: Boolean, run: () -> Unit) = Ui.text(context, label, 15f, if (main) Ui.DARK else Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(46)
            background = Ui.pressable(if (main) Ui.PINK else Ui.FIELD, dp(23).toFloat())
            isFocusable = true
            setOnClickListener { run() }
        }
        bubble.addView(LinearLayout(context).apply {
            addView(if (at == 0) button("Saltar", false) { close() } else button("Atrás", false) { show(at - 1) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(button(if (last) "Listo" else "Siguiente", true) { if (last) close() else show(at + 1) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1.6f).apply { marginStart = dp(10) })
        }, MiniUi.below(context, 14))
        requestLayout()
        invalidate()
    }

    fun close() { closed() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnPreDrawListener(follow) }
    override fun onDetachedFromWindow() { viewTreeObserver.removeOnPreDrawListener(follow); super.onDetachedFromWindow() }

    /** El cartel va del lado donde hay más lugar. */
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val from = top + dp(12)
        val to = maxOf(from, height - bottom - dp(12) - bubble.height)
        val lit = spot
        val y = when {
            lit == null -> (from + to) / 2
            lit.centerY() < height / 2f -> lit.bottom.toInt() + dp(20)
            else -> lit.top.toInt() - dp(20) - bubble.height
        }
        bubble.translationY = (y.coerceIn(from, to) - bubble.top).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        val lit = spot?.let { RectF(it).apply { inset(-dp(6).toFloat(), -dp(6).toFloat()) } }
        val radius = dp(18).toFloat()
        shade.rewind()
        shade.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        if (lit != null) shade.addRoundRect(lit, radius, radius, Path.Direction.CW)
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(if (lit == null) 110 else 175, 0, 0, 0)
        canvas.drawPath(shade, paint)
        if (lit == null) return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(3).toFloat()
        paint.color = Skin.now.accent
        canvas.drawRoundRect(lit, radius, radius, paint)
    }

    companion object {
        /** Dónde está [view] dentro de [root]; null si no se ve. */
        fun area(root: View, vararg views: View): RectF? {
            val zero = IntArray(2).also(root::getLocationInWindow)
            val spot = IntArray(2)
            return views.filter { it.isShown && it.width > 0 && it.height > 0 }.map {
                it.getLocationInWindow(spot)
                RectF((spot[0] - zero[0]).toFloat(), (spot[1] - zero[1]).toFloat(), (spot[0] - zero[0] + it.width).toFloat(), (spot[1] - zero[1] + it.height).toFloat())
            }.reduceOrNull { a, b -> a.apply { union(b) } }
        }
    }
}
