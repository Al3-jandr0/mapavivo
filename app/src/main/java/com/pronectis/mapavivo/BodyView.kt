package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** El cuerpo de frente y de espalda, con cada grupo muscular más encendido cuanto más se trabajó. */
class BodyView(context: Context, private val sets: Map<Muscle, Float>, private val goal: Int = Muscle.GOAL) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init { contentDescription = "Músculos trabajados: " + sets.filterValues { it > 0 }.keys.joinToString { it.title }.ifEmpty { "ninguno" } }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else (width * H / W).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width / W, height / H)
        canvas.translate((width - W * scale) / 2, (height - H * scale) / 2)
        canvas.scale(scale, scale)
        for ((side, shapes) in listOf(FRONT, BACK).withIndex()) {
            canvas.save()
            canvas.translate(side * 110f - 10f, 0f)
            paint.color = MiniUi.FIELD
            canvas.drawPath(SHAPE, paint)
            for ((muscle, path) in shapes) { paint.color = color(muscle); canvas.drawPath(path, paint) }
            canvas.restore()
        }
    }

    private fun color(muscle: Muscle): Int {
        val part = ((sets[muscle] ?: 0f) / goal).coerceIn(0f, 1f)
        if (part == 0f) return IDLE
        // Ya con una serie se tiene que notar.
        val t = 0.3f + 0.7f * part
        fun mix(from: Int, to: Int) = (from + (to - from) * t).toInt()
        return Color.rgb(mix(Color.red(IDLE), Color.red(MiniUi.PINK)), mix(Color.green(IDLE), Color.green(MiniUi.PINK)), mix(Color.blue(IDLE), Color.blue(MiniUi.PINK)))
    }

    private companion object {
        const val W = 190f
        const val H = 194f
        val IDLE get() = Skin.now.idle
        private val mirror = Matrix().apply { setScale(-1f, 1f, 50f, 0f) }

        /** Lee "M x y", "L x y", "C x1 y1 x2 y2 x y" y "Z". Está dibujado medio cuerpo: el otro lado es su espejo. */
        private fun path(data: String) = Path().apply {
            for (part in Regex("([MLCZ])([^MLCZ]*)").findAll(data)) {
                val n = part.groupValues[2].trim().split(' ').filter { it.isNotEmpty() }.map { it.toFloat() }
                when (part.groupValues[1]) {
                    "M" -> moveTo(n[0], n[1])
                    "L" -> lineTo(n[0], n[1])
                    "C" -> n.chunked(6).forEach { cubicTo(it[0], it[1], it[2], it[3], it[4], it[5]) }
                    else -> close()
                }
            }
            addPath(Path(this).apply { transform(mirror) })
        }

        val SHAPE = path("M49.5 3C57 3 60 8 59 15C58 21 55 24 54 26L54 31C60 34 70 34 74 40C78 47 77 56 79 66C82 76 86 88 88 97C90 101 89 107 86 108C83 107 82 102 82 98C77 90 73 80 71 70L69 60C68 70 66 78 66 84C69 92 70 102 69 114C69 124 68 130 66 138C68 148 67 160 64 172L63 182C67 186 70 189 69 191L58 191C57 186 57 180 57 174C55 162 54 150 55 140C54 128 52 116 49.5 102Z")
        val FRONT = listOf(
            Muscle.HOMBROS to path("M63 35C70 35 75 40 75 50C71 49 67 45 64 40Z"),
            Muscle.PECHO to path("M51 37L61 36C64 42 67 46 69 50C66 57 57 59 51 56Z"),
            Muscle.BICEPS to path("M71 51C75 52 77 57 77 65C75 67 73 67 72 66C70 61 69 56 69 52Z"),
            Muscle.ABDOMEN to path("M51 59C56 61 61 60 65 57C66 67 64 76 64 84C60 90 55 96 51 97Z"),
            Muscle.CUADRICEPS to path("M53 100C58 96 62 92 65 88C68 98 68 112 66 128C64 134 60 135 57 133C55 122 53 112 53 100Z"),
        )
        val BACK = listOf(
            Muscle.ESPALDA to path("M51 30C53 34 57 35 61 36C63 42 67 47 68 52C67 62 62 70 55 76L51 78Z"),
            Muscle.HOMBROS to path("M64 36C70 36 75 41 75 50C71 49 66 45 63 42Z"),
            Muscle.TRICEPS to path("M70 50C74 51 77 56 78 65C76 67 74 67 73 66C70 61 69 56 70 50Z"),
            Muscle.GLUTEOS to path("M51 86C56 82 62 82 66 88C69 96 68 102 65 105C60 108 54 107 51 103Z"),
            Muscle.ISQUIOS to path("M53 109C58 110 63 110 67 108C68 118 67 126 65 134C62 137 59 137 57 135C55 126 53 118 53 109Z"),
            Muscle.GEMELOS to path("M57 141C61 138 65 139 66 143C67 152 65 160 62 164C58 161 56 151 57 141Z"),
        )
    }
}
