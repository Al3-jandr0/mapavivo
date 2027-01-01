package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import kotlin.math.roundToInt

/**
 * Panel para retocar el estilo elegido con el mapa a la vista. Cada cambio se guarda solo y se ve
 * en el momento; [changed] recarga el mapa y [tilt] lo inclina (el 3D no se nota desde arriba).
 */
class StyleEditor(
    private val activity: Activity,
    private val prefs: Prefs,
    private val changed: () -> Unit,
    private val tilt: (Boolean) -> Unit,
) {
    private val look = Look.of(activity, prefs.world)
    private val handler = Handler(Looper.getMainLooper())

    private fun dp(value: Int) = Ui.dp(activity, value)
    private fun row(top: Int = 0) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }

    private val commit = Runnable { look.save(prefs); changed() }

    /** Junta los cambios seguidos (por ejemplo, al arrastrar un control) en una sola recarga. */
    private fun commitSoon() {
        handler.removeCallbacks(commit)
        handler.postDelayed(commit, 180)
    }

    private fun commitNow() {
        handler.removeCallbacks(commit)
        commit.run()
    }

    fun show() {
        Ui.sheet(activity, "Personalizar ${prefs.world.title}", 0.42f, dim = false) { dialog, box ->
            box.addView(heading("Capas"))
            Part.entries.forEach { part -> box.addView(toggle(part), row()) }

            box.addView(heading("Tamaños"), row(8))
            slider(box, "Ancho de las calles", 0.5f, 3f, look.roadWidth) { look.setRoadWidth(it) }
            slider(box, "Altura de los edificios", 0.5f, 5f, look.buildingHeight) { look.setBuildingHeight(it) }

            box.addView(heading("Colores"), row(8))
            Tint.entries.forEach { tint -> box.addView(colorRow(dialog, tint), row()) }

            box.addView(Ui.wideButton(activity, "Volver al original", Ui.FIELD, Color.WHITE) {
                handler.removeCallbacks(commit)
                prefs.saveTweaks(prefs.world, null)
                changed()
                dialog.dismiss()
            }, row(18))
        }
    }

    private fun heading(text: String) = Ui.text(activity, text, 13f, Ui.MUTED, bold = true)

    private fun toggle(part: Part) = Switch(activity).skin().apply {
        text = part.title
        Ui.lead(this, text)
        textSize = 16f
        setTextColor(Color.WHITE)
        minHeight = dp(50)
        isChecked = look.shows(part)
        setOnCheckedChangeListener { _, on ->
            look.set(part, on)
            commitNow()
            if (part == Part.BUILDINGS_3D && on && !prefs.tilt3d) tilt(true)
        }
    }

    private fun slider(box: LinearLayout, label: String, from: Float, to: Float, value: Float, change: (Float) -> Unit) {
        val title = Ui.text(activity, "", 16f)
        fun paint(v: Float) { title.text = "%s: %.1f×".format(label, v) }
        paint(value)
        box.addView(title, row(10))
        box.addView(SeekBar(activity).skin().apply {
            contentDescription = label
            max = ((to - from) * 10).roundToInt()
            progress = ((value - from) * 10).roundToInt()
            setOnSeekBarChangeListener(onSlide {
                val v = from + it / 10f
                paint(v)
                change(v)
                commitSoon()
            })
        }, LinearLayout.LayoutParams(Ui.MATCH, dp(44)))
    }

    private fun swatch(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(dp(2), 0x66FFFFFF)
    }

    private fun colorRow(parent: Dialog, tint: Tint) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(50)
        contentDescription = "Color: ${tint.title}"
        addView(Ui.text(context, tint.title, 16f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val dot = View(context).apply { background = swatch(look.color(tint)) }
        addView(dot, LinearLayout.LayoutParams(dp(32), dp(32)))
        setOnClickListener {
            // El editor se esconde mientras se elige el color, así el mapa queda a la vista.
            parent.hide()
            pickColor(tint) {
                dot.background = swatch(look.color(tint))
                parent.show()
            }
        }
    }

    /** Elegir un color: muestras rápidas o matiz, intensidad y brillo. */
    private fun pickColor(tint: Tint, closed: () -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(look.color(tint), hsv)
        val dialog = Ui.sheet(activity, tint.title, 0.42f, dim = false) { dialog, box ->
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
                look.set(tint, Color.HSVToColor(hsv))
                paint()
                commitSoon()
            }
            box.addView(sample, LinearLayout.LayoutParams(Ui.MATCH, dp(40)))

            SWATCHES.chunked(8).forEach { group ->
                box.addView(LinearLayout(activity).apply {
                    group.forEach { color ->
                        addView(LinearLayout(context).apply {
                            gravity = Gravity.CENTER
                            contentDescription = Look.css(color)
                            addView(View(context).apply { background = swatch(color) }, LinearLayout.LayoutParams(dp(30), dp(30)))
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
        dialog.setOnDismissListener { closed() }
    }

    private fun track(colors: IntArray) =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply { cornerRadius = dp(17).toFloat() }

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

    private companion object {
        /** Rosas, naranjas, violetas y turquesas del estilo GTA VI, más algunos neutros. */
        val SWATCHES = longArrayOf(
            0xFFFF7EB6, 0xFFF0647C, 0xFFFF8F66, 0xFFFFD483, 0xFF8A4A92, 0xFF2B1442, 0xFF35ECE2, 0xFF2B7C9F,
            0xFFF79BC2, 0xFFFF4FAE, 0xFF7FAE7B, 0xFF94A7C9, 0xFFC7CCD8, 0xFFFFFFFF, 0xFF282E4B, 0xFF0E0A20,
        ).map { it.toInt() }
    }
}
