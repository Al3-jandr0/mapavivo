package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import kotlin.math.roundToInt

/** Elegir y acomodar el reloj. Lo usan los ajustes (para el fondo) y la pantalla de inicio; es el mismo en los dos. */
object ClockSheet {
    /** [switch]: si se puede apagar; en la pantalla de inicio siempre está. [changed] corre con cada cambio, para verlo en vivo. */
    fun show(activity: Activity, switch: Boolean, changed: () -> Unit): Dialog = Ui.sheet(activity, "Reloj del inicio", if (switch) 0.68f else 0.5f, dim = false) { _, box ->
        val prefs = Prefs(activity)
        fun toggle(label: String, value: Boolean, change: (Boolean) -> Unit) = box.addView(Switch(activity).skin().apply {
            text = label
            Ui.lead(this, text)
            textSize = 16f
            setTextColor(Color.WHITE)
            minHeight = Ui.dp(activity, 50)
            isChecked = value
            setOnCheckedChangeListener { _, on -> change(on); changed() }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        fun slider(label: String, from: Float, to: Float, value: Float, change: (Float) -> Unit) {
            box.addView(Ui.text(activity, label, 16f).apply { setPadding(0, Ui.dp(activity, 8), 0, 0) })
            box.addView(SeekBar(activity).skin().apply {
                contentDescription = label
                max = 100
                progress = ((value - from) / (to - from) * 100).roundToInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, at: Int, byUser: Boolean) {
                        if (byUser) { change(from + (to - from) * at / 100f); changed() }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(activity, 44)))
        }
        if (switch) toggle("Mostrar el reloj", prefs.clock) { prefs.clock = it }
        // Cada reloj tiene sus lados: al cambiar de uno a otro se vuelven a armar.
        val side = LinearLayout(activity)
        fun sides() {
            side.removeAllViews()
            val list = prefs.clockStyle.sides
            side.addView(Ui.chips(activity, list.map { it.title }, list.indexOf(prefs.clockSide)) { prefs.clockSide = list[it]; changed() })
        }
        box.addView(Ui.chips(activity, ClockStyle.entries.map { it.title }, prefs.clockStyle.ordinal) { prefs.clockStyle = ClockStyle.entries[it]; changed(); sides() })
        box.addView(side, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 10) })
        sides()
        val color = LinearLayout(activity)
        val scroll = IntArray(1)
        fun paint() {
            color.removeAllViews()
            color.addView(IconSheet.tones(activity, "Color del reloj (paleta ${prefs.world.title})", prefs.clockInk, scroll) { prefs.clockInk = it; changed(); paint() },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        paint()
        box.addView(color, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 14) })
        toggle("Mostrar la fecha", prefs.clockWeek) { prefs.clockWeek = it }
        slider("Tamaño", 0.6f, 1.25f, prefs.clockSize) { prefs.clockSize = it }
        slider("Altura en la pantalla", 0f, 1f, prefs.clockPlace) { prefs.clockPlace = it }
        box.addView(Ui.text(activity, if (switch) "Si ya tenés un reloj en un widget, sacalo para que no se encimen. En la pantalla de bloqueo no aparece. Al tocarlo se abren las alarmas, el cronómetro y el temporizador."
            else "Al tocar el reloj se abren las alarmas, el cronómetro y el temporizador. Si lo mantenés apretado, volvés acá.", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(activity, 8), 0, 0) })
        if (switch) box.addView(Ui.wideButton(activity, "Abrir alarmas y temporizador", Ui.FIELD, Color.WHITE) { ClockActivity.start(activity) },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 14) })
    }
}
