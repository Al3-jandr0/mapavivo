package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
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

    private fun colorRow(parent: Dialog, tint: Tint) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(50)
        contentDescription = "Color: ${tint.title}"
        addView(Ui.text(context, tint.title, 16f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val dot = View(context).apply { background = ColorPicker.swatch(activity, look.color(tint)) }
        addView(dot, LinearLayout.LayoutParams(dp(32), dp(32)))
        setOnClickListener {
            // El editor se esconde mientras se elige el color, así el mapa queda a la vista.
            parent.hide()
            pickColor(tint) {
                dot.background = ColorPicker.swatch(activity, look.color(tint))
                parent.show()
            }
        }
    }

    private fun pickColor(tint: Tint, closed: () -> Unit) =
        ColorPicker.show(activity, tint.title, look.color(tint)) { look.set(tint, it); commitSoon() }.setOnDismissListener { closed() }

    private fun onSlide(moved: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) { if (fromUser) moved(value) }
        override fun onStartTrackingTouch(bar: SeekBar) = Unit
        override fun onStopTrackingTouch(bar: SeekBar) = Unit
    }
}
