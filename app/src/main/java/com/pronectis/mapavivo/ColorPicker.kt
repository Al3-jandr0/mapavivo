package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import kotlin.math.roundToInt

/** Panel para elegir cualquier color. Lo usan el editor de estilos y el reloj. */
object ColorPicker {
    fun swatch(context: Context, color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(Ui.dp(context, 2), 0x66FFFFFF)
    }

    /** Elegir un color: muestras rápidas o matiz, intensidad y brillo. */
    fun show(activity: Activity, title: String, start: Int, picked: (Int) -> Unit): Dialog {
        fun dp(value: Int) = Ui.dp(activity, value)
        fun row(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }
        fun track(colors: IntArray) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply { cornerRadius = dp(17).toFloat() }
        val hsv = FloatArray(3)
        Color.colorToHSV(start, hsv)
        return Ui.sheet(activity, title, 0.56f, dim = false) { dialog, box ->
            val sample = Ui.text(activity, "", 14f, bold = true).apply { gravity = Gravity.CENTER }
            val bars = mutableListOf<SeekBar>()
            fun paint() {
                val color = Color.HSVToColor(hsv)
                sample.text = Look.css(color)
                sample.background = Ui.rounded(color, dp(14).toFloat())
                sample.setTextColor(if (Color.luminance(color) > 0.4f) Ui.DARK else Color.WHITE)
                if (bars.size == 3) {
                    bars[0].background = track(IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f % 360f, 1f, 1f)) })
                    bars[1].background = track(intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])), Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2]))))
                    bars[2].background = track(intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f))))
                }
            }
            fun apply() {
                paint()
                picked(Color.HSVToColor(hsv))
            }
            box.addView(sample, LinearLayout.LayoutParams(Ui.MATCH, dp(40)))

            SWATCHES.chunked(8).forEach { group ->
                box.addView(LinearLayout(activity).apply {
                    group.forEach { color ->
                        addView(LinearLayout(context).apply {
                            gravity = Gravity.CENTER
                            contentDescription = Look.css(color)
                            addView(View(context).apply { background = swatch(activity, color) }, LinearLayout.LayoutParams(dp(30), dp(30)))
                            setOnClickListener {
                                Color.colorToHSV(color, hsv)
                                syncBars(bars, hsv)
                                apply()
                            }
                        }, LinearLayout.LayoutParams(0, dp(44), 1f))
                    }
                }, row(4))
            }

            listOf("Matiz" to 360, "Intensidad" to 100, "Brillo" to 100).forEachIndexed { i, (label, top) ->
                box.addView(Ui.text(activity, label, 13f, Ui.MUTED), row(12))
                val bar = SeekBar(activity).skin().apply {
                    contentDescription = label
                    max = top
                    progressDrawable = null
                    setOnSeekBarChangeListener(onSlide {
                        hsv[i] = if (i == 0) it.toFloat() % 360f else it / 100f
                        apply()
                    })
                }
                bars += bar
                box.addView(bar, LinearLayout.LayoutParams(Ui.MATCH, dp(34)).apply { topMargin = dp(6) })
            }
            syncBars(bars, hsv)
            paint()
            box.addView(Ui.wideButton(activity, "Listo", Ui.PINK, Ui.DARK) { dialog.dismiss() }, row(18))
        }
    }

    private fun syncBars(bars: List<SeekBar>, hsv: FloatArray) {
        bars[0].progress = hsv[0].roundToInt()
        bars[1].progress = (hsv[1] * 100).roundToInt()
        bars[2].progress = (hsv[2] * 100).roundToInt()
    }

    private fun onSlide(moved: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) { if (fromUser) moved(value) }
        override fun onStartTrackingTouch(bar: SeekBar) = Unit
        override fun onStopTrackingTouch(bar: SeekBar) = Unit
    }

    /** Rosas, naranjas, violetas y turquesas del estilo GTA VI, más algunos neutros. */
    private val SWATCHES = longArrayOf(
        0xFFFF7EB6, 0xFFF0647C, 0xFFFF8F66, 0xFFFFD483, 0xFF8A4A92, 0xFF2B1442, 0xFF35ECE2, 0xFF2B7C9F,
        0xFFF79BC2, 0xFFFF4FAE, 0xFF7FAE7B, 0xFF94A7C9, 0xFFC7CCD8, 0xFFFFFFFF, 0xFF282E4B, 0xFF0E0A20,
    ).map { it.toInt() }
}
