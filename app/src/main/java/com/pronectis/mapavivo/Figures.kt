package com.pronectis.mapavivo

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private class P(val x: Float, val y: Float) {
    operator fun plus(o: P) = P(x + o.x, y + o.y)
    operator fun times(k: Float) = P(x * k, y * k)
}

/** El dibujo de un ejercicio: un muñeco en dos poses, con los objetos que usa. Los datos están en assets/figuras.txt. */
class Figure private constructor(private val front: Boolean, private val props: List<Prop>, private val one: Map<Char, FloatArray>, two: Map<Char, FloatArray>, val still: Float) {
    private class Prop(val name: String, val n: List<Float>)

    private val two = one + two

    private fun mix(key: Char, part: Float): FloatArray? {
        val from = one[key] ?: return two[key]
        val to = two.getValue(key)
        // El tercer número, para qué lado dobla, no se mezcla.
        return FloatArray(to.size) { if (it == 2) (if (part < 0.5f) from.getOrElse(2) { to[2] } else to[2]) else from[it] + (to[it] - from[it]) * part }
    }

    /** Dibuja sobre un lienzo de 100 x 100. [part] va de 0, la primera pose, a 1. [back] es el color de atrás, para separar los brazos del cuerpo. */
    fun draw(canvas: Canvas, pen: Paint, part: Float, muscle: Muscle?, back: Int) {
        fun circle(at: P, r: Float, color: Int) { pen.color = color; canvas.drawCircle(at.x, at.y, r, pen) }
        fun limb(a: P, b: P, w: Float, color: Int, end: Float = w) {
            pen.color = color
            canvas.drawCircle(a.x, a.y, w / 2, pen)
            canvas.drawCircle(b.x, b.y, end / 2, pen)
            val d = hypot(b.x - a.x, b.y - a.y)
            if (d < 0.01f) return
            val nx = -(b.y - a.y) / d / 2
            val ny = (b.x - a.x) / d / 2
            shape.rewind()
            shape.moveTo(a.x + nx * w, a.y + ny * w); shape.lineTo(b.x + nx * end, b.y + ny * end)
            shape.lineTo(b.x - nx * end, b.y - ny * end); shape.lineTo(a.x - nx * w, a.y - ny * w); shape.close()
            canvas.drawPath(shape, pen)
        }
        fun rect(l: Float, t: Float, r: Float, b: Float, color: Int = PROP) { pen.color = color; canvas.drawRect(l, t, r, b, pen) }
        fun one(key: Char, other: Float) = mix(key, part)?.get(0) ?: other
        /** Un codo o una rodilla: dónde queda la articulación y hasta dónde llega la punta. */
        fun bend(from: P, to: FloatArray, a: Float, b: Float, other: Float): Pair<P, P> {
            val far = hypot(to[0] - from.x, to[1] - from.y).coerceAtLeast(0.01f)
            val u = P((to[0] - from.x) / far, (to[1] - from.y) / far)
            val d = far.coerceIn(abs(a - b) + 0.01f, a + b - 0.01f)
            val x = (a * a - b * b + d * d) / (2 * d)
            val h = sqrt((a * a - x * x).coerceAtLeast(0f)) * if (to[2] == 0f) other else to[2]
            return P(from.x + u.x * x - u.y * h, from.y + u.y * x + u.x * h) to P(from.x + u.x * d, from.y + u.y * d)
        }

        val hip = mix('h', part)!!.let { P(it[0], it[1]) }
        val turn = Math.toRadians(one('t', 90f).toDouble())
        val short = one('k', 1f)
        val legs = 18 * one('j', 1f)
        val up = P(cos(turn).toFloat(), -sin(turn).toFloat())
        val ahead = P(-up.y, up.x)
        val neck = hip + up * (24 * short)
        val a = mix('a', part)!!
        val l = mix('l', part)!!
        fun mirror(p: FloatArray) = floatArrayOf(100 - p[0], p[1], -p[2])
        val b = mix('b', part) ?: if (front) mirror(a) else a
        val m = mix('m', part) ?: if (front) mirror(l) else l
        val sideA = if (front) P(neck.x + 7.5f, neck.y) else neck
        val sideB = if (front) P(neck.x - 7.5f, neck.y) else neck
        val hipA = if (front) P(hip.x + 4, hip.y) else hip
        val hipB = if (front) P(hip.x - 4, hip.y) else hip
        val (elbowA, handA) = bend(sideA, a, 13f, 12f, 1f)
        val (elbowB, handB) = bend(sideB, b, 13f, 12f, 1f)
        val (kneeA, footA) = bend(hipA, l, legs, legs, -1f)
        val (kneeB, footB) = bend(hipB, m, legs, legs, -1f)
        val toe = one('p', 0f)
        val far = if (front) BODY else FAR

        fun bell(at: P, tall: Boolean = false) {
            val x = if (tall) 0f else 5f
            val y = if (tall) 5f else 0f
            limb(P(at.x - x, at.y - y), P(at.x + x, at.y + y), 2f, PROP)
            for (s in listOf(-1, 1)) limb(P(at.x + s * x - y / 2, at.y + s * y - x / 2), P(at.x + s * x + y / 2, at.y + s * y + x / 2), 3f, PROP)
        }
        fun disc(at: P, r: Float) { circle(at, r, PROP); circle(at, r - 1.4f, back); circle(at, r - 2.6f, PROP); circle(at, 1.5f, back) }

        // Lo que va detrás del cuerpo.
        rect(0f, 91f, 100f, 92f, FLOOR)
        for (prop in props) {
            val n = prop.n
            when (prop.name) {
                "bench" -> { rect(n[0], n[1], n[2], n[1] + 4); rect(n[0] + 6, n[1], n[0] + 9, 91f); rect(n[2] - 9, n[1], n[2] - 6, 91f) }
                "seat" -> { rect(n[0], n[2], n[1], n[2] + 4); rect((n[0] + n[1]) / 2 - 1.5f, n[2], (n[0] + n[1]) / 2 + 1.5f, 91f) }
                "pad" -> limb(P(n[0], n[1]), P(n[2], n[3]), 4f, PROP)
                "box" -> rect(n[0], n[2], n[1], 91f)
                "step" -> rect(n[0], n[2], n[1], 95f)
                "rail" -> { rect(n[0], n[2], n[1], n[2] + 3); rect(n[1] - 3, n[2], n[1], 91f) }
                "col" -> rect(n[0] - 1.5f, 4f, n[0] + 1.5f, 91f)
                "wall" -> rect(n[0] - 4, 8f, n[0], 91f)
                "wall2" -> rect(n[0], 8f, n[0] + 4, 91f)
                "fixed" -> limb(P(n[0], n[2]), P(n[1], n[2]), 3f, PROP)
                // En el centro tira de la barra que une las dos manos.
                "cable" -> limb(P(n[0], n[1]), if (front && n[0] == 50f) P(50f, handA.y) else handA, 1f, PROP)
                "cableb" -> limb(P(n[0], n[1]), handB, 1f, PROP)
                "cablefoot" -> limb(P(n[0], n[1]), footA, 1f, PROP)
                "lever" -> limb(P(n[0], n[1]), handA, 3f, PROP)
                "shoulder" -> limb(P(n[0], neck.y - 4), P(neck.x - 2, neck.y - 4), 4f, PROP)
            }
        }

        val thigh = muscle == Muscle.CUADRICEPS || muscle == Muscle.ISQUIOS
        val arm = muscle == Muscle.BICEPS || muscle == Muscle.TRICEPS
        fun leg(from: P, knee: P, foot: P, angle: Float, color: Int, works: Boolean) {
            limb(from, knee, 8.5f, if (works && thigh) HOT else color, 6.5f)
            limb(knee, foot, 6.5f, if (works && muscle == Muscle.GEMELOS) HOT else color, 4.2f)
            if (front) limb(foot, P(foot.x + if (foot.x > 50) 2 else -2, foot.y + 1), 4.5f, color)
            else Math.toRadians(angle.toDouble()).let { limb(foot, P(foot.x + cos(it).toFloat() * 6.5f, foot.y - sin(it).toFloat() * 6.5f + if (angle == 0f) 1 else 0), 4f, color, 3.4f) }
        }
        fun arm(from: P, elbow: P, hand: P, color: Int, works: Boolean) {
            limb(from, elbow, 6f, if (works && arm) HOT else color, 5f)
            limb(elbow, hand, 5f, color, 3.8f)
            circle(hand, 2.4f, color)
        }

        leg(hipB, kneeB, footB, one('q', toe), far, front)
        if (!front) arm(sideB, elbowB, handB, far, false)
        if (front) {
            pen.color = BODY
            shape.rewind()
            shape.moveTo(neck.x - 9, neck.y - 1); shape.lineTo(neck.x + 9, neck.y - 1); shape.lineTo(hip.x + 6, hip.y + 2); shape.lineTo(hip.x - 6, hip.y + 2); shape.close()
            canvas.drawPath(shape, pen)
            when (muscle) {
                Muscle.PECHO -> limb(P(neck.x - 4, neck.y + 5 * short), P(neck.x + 4, neck.y + 5 * short), 7 * maxOf(short, 0.6f), HOT)
                Muscle.ESPALDA -> {
                    pen.color = HOT
                    shape.rewind()
                    shape.moveTo(neck.x - 8, neck.y + 2); shape.lineTo(neck.x + 8, neck.y + 2); shape.lineTo(hip.x + 3, hip.y - 5 * short); shape.lineTo(hip.x - 3, hip.y - 5 * short); shape.close()
                    canvas.drawPath(shape, pen)
                }
                Muscle.ABDOMEN -> limb(P(hip.x, hip.y - 4), P(hip.x, hip.y - 12), 8f, HOT)
                else -> { }
            }
        } else limb(hip, neck + up * -2f, 9f, BODY, 11f)
        val head = neck + up * (10 * if (front) short else 1f)
        limb(neck, head, 4.5f, BODY)
        circle(head, 6.3f, BODY)
        // Un borde del color de atrás separa la pierna y el brazo cercanos de lo que tapan.
        if (!front && footA.x != footB.x) limb(kneeA, footA, 8f, back, 5.7f)
        leg(hipA, kneeA, footA, toe, BODY, true)
        if (!front) {
            fun on(along: Float, out: Float) = hip + up * (24 * along) + ahead * out
            when (muscle) {
                Muscle.PECHO -> limb(on(0.62f, 2.2f), on(0.86f, 1.8f), 6f, HOT)
                Muscle.ESPALDA -> limb(on(0.35f, -2.2f), on(0.85f, -2f), 5f, HOT, 6.5f)
                Muscle.ABDOMEN -> limb(on(0.12f, 1.6f), on(0.55f, 2f), 6f, HOT)
                Muscle.GLUTEOS -> circle(hip + ahead * -1.5f, 5.4f, HOT)
                else -> { }
            }
        } else if (muscle == Muscle.GLUTEOS) limb(P(hip.x - 3, hip.y), P(hip.x + 3, hip.y), 7f, HOT)

        // Lo que se sostiene, entre el cuerpo y el brazo de adelante.
        val split = handA.x != handB.x || handA.y != handB.y
        for (prop in props) {
            val n = prop.n
            when (prop.name) {
                "disc" -> disc(handA, n[0])
                "trap" -> disc(neck + up * -1f + ahead * -4f, n[0])
                "hip" -> disc(hip + ahead * 8f, n[0])
                "hipbell" -> bell(hip + ahead * 7f)
                "hbar" -> limb(P(handA.x + 8, handA.y), P(handB.x - 8, handB.y), 2.4f, PROP)
                "plates" -> for (x in listOf(handA.x + 10, handB.x - 10)) limb(P(x, handA.y - 6), P(x, handA.y + 6), 4f, PROP)
                "roll" -> circle(P(footA.x + if (footA.y > 70) 2 else 0, footA.y - 3), 3.4f, PROP)
                "sled" -> {
                    val u = Math.toRadians(toe.toDouble()).let { P(cos(it).toFloat(), -sin(it).toFloat()) }
                    val at = P(footA.x + 2.2f, footA.y - 2.6f)
                    limb(at + u * -8f, at + u * 12f, 3f, PROP)
                    limb(P(36f, 90f), P(80f, 46f), 1.6f, PROP)
                }
                "bag" -> { pen.color = PROP; canvas.drawRoundRect(handA.x - 7, handA.y, handA.x + 7, handA.y + 17, 4f, 4f, pen) }
                "both" -> if (split) bell(handB)
                "bellv" -> if (split) bell(handB, tall = true)
            }
        }
        if (front) arm(sideB, elbowB, handB, BODY, true)
        else { limb(sideA, elbowA, 8f, back, 7f); limb(elbowA, handA, 7f, back, 5.8f); if (muscle == null || !arm) limb(neck, neck + (elbowA + neck * -1f) * 0.25f, 7f, BODY) }
        arm(sideA, elbowA, handA, BODY, true)
        if (muscle == Muscle.HOMBROS) { circle(sideA, 4.4f, HOT); if (front) circle(sideB, 4.4f, HOT) }
        for (prop in props) when (prop.name) {
            "bell", "both", "single" -> { bell(handA); if (front && prop.name == "bell") bell(handB) }
            "bellv" -> bell(handA, tall = true)
            "grip" -> { circle(handA, 3f, PROP); if (front) circle(handB, 3f, PROP) }
        }
    }

    companion object {
        private val BODY get() = Skin.now.body
        private val FAR get() = MiniUi.LILAC
        private val HOT get() = MiniUi.PINK
        private val PROP get() = Skin.now.prop
        private val FLOOR get() = Skin.now.floor
        private val shape = Path()

        private fun pose(text: String): Map<Char, FloatArray> = text.split(' ').filter { '=' in it }.associate { piece ->
            val n = piece.substring(2).split(',')
            piece[0] to if (n.size == 1) floatArrayOf(n[0].toFloat()) else floatArrayOf(n[0].toFloat(), n[1].toFloat(), when (n.getOrNull(2)) { "+" -> 1f; "-" -> -1f; else -> 0f })
        }

        private var all: Map<String, Figure>? = null

        fun of(context: Context, name: String): Figure? = (all ?: context.assets.open("figuras.txt").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() && it[0] != '#' }.associate { line ->
                val (title, view, props, one, two) = line.split('|')
                title to Figure(view == "F", props.split(';').filter { it.isNotEmpty() }.map { p -> p.split(' ').let { Prop(it[0], it.drop(1).map(String::toFloat)) } },
                    pose(one), pose(two), if (one.startsWith("*")) 0f else 1f)
            }
        }.also { all = it })[Moves.of(name)?.name]
    }
}

/** El muñeco de un ejercicio, o una mancuerna si es uno propio. Con [moves] va y viene entre las dos poses. */
class FigureView(context: Context, name: String, private val moves: Boolean = false, private val back: Int = MiniUi.FIELD) : View(context) {
    private val figure = Figure.of(context, name)
    private val muscle = Moves.of(name)?.muscle
    private val other = if (figure == null) context.getDrawable(R.drawable.l_dumbbell)?.mutate()?.apply { setTint(MiniUi.SUB) } else null
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private var part = figure?.still ?: 0f
    private var animator: ValueAnimator? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(back)
        val side = minOf(width, height).toFloat()
        canvas.translate((width - side) / 2, (height - side) / 2)
        if (figure == null) { other?.run { val pad = (side * 0.28f).toInt(); setBounds(pad, pad, side.toInt() - pad, side.toInt() - pad); draw(canvas) }; return }
        canvas.scale(side / 100, side / 100)
        figure.draw(canvas, pen, part, muscle, back)
    }

    override fun onVisibilityAggregated(visible: Boolean) {
        super.onVisibilityAggregated(visible)
        animator?.cancel()
        animator = if (!visible || !moves || figure == null || !ValueAnimator.areAnimatorsEnabled()) null else ValueAnimator.ofFloat(0f, 0f, 1f, 1f).apply {
            duration = 1300
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { part = it.animatedValue as Float; invalidate() }
            start()
        }
    }
}
