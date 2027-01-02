package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import kotlin.math.roundToInt

/** Elegir y acomodar el reloj. Lo usan los ajustes (para el fondo) y la pantalla de inicio; es el mismo en los dos. */
object ClockSheet {
    /** [switch]: si se puede apagar; en la pantalla de inicio siempre está. [changed] corre con cada cambio, para verlo en vivo. */
    fun show(activity: Activity, switch: Boolean, changed: () -> Unit): Dialog = Ui.sheet(activity, "Reloj del inicio", if (switch) 0.68f else 0.5f, dim = false) { dialog, box ->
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
        var part = ClockPart.HORA
        fun paint() {
            color.removeAllViews()
            color.addView(swatches(activity, dialog, prefs, part, scroll) { value -> prefs.setClockColor(part, value); changed(); paint() }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        }
        paint()
        box.addView(Ui.iconText(activity, "Colores (paleta ${prefs.world.title})", 14f, Ui.MUTED), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 14); bottomMargin = Ui.dp(activity, 8) })
        box.addView(Ui.chips(activity, ClockPart.entries.map { it.title }, 0) { part = ClockPart.entries[it]; scroll[0] = 0; paint() })
        box.addView(color, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 12) })
        toggle("Mostrar la fecha", prefs.clockWeek) { prefs.clockWeek = it }
        slider("Tamaño", 0.6f, 1.25f, prefs.clockSize) { prefs.clockSize = it }
        slider("Altura en la pantalla", 0f, 1f, prefs.clockPlace) { prefs.clockPlace = it }
        box.addView(Ui.text(activity, if (switch) "Si ya tenés un reloj en un widget, sacalo para que no se encimen. En la pantalla de bloqueo no aparece. Al tocarlo se abren las alarmas, el cronómetro y el temporizador."
            else "Al tocar el reloj se abren las alarmas, el cronómetro y el temporizador. Si lo mantenés apretado, volvés acá.", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(activity, 8), 0, 0) })
        if (switch) box.addView(Ui.wideButton(activity, "Abrir alarmas y temporizador", Ui.FIELD, Color.WHITE) { ClockActivity.start(activity) },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 14) })
    }

    /** Automático, ninguno (solo el fondo), los de la paleta y uno propio. Lo elegido se guarda como en [Prefs.clockColor]. */
    private fun swatches(activity: Activity, parent: Dialog, prefs: Prefs, part: ClockPart, scroll: IntArray, picked: (String?) -> Unit) = HorizontalScrollView(activity).apply {
        fun dp(value: Int) = Ui.dp(activity, value)
        val now = prefs.clockColor(part)
        val name = "${part.title}:"
        val own = now?.let(ClockPart::parse)
        val row = LinearLayout(context)
        fun ring(shape: GradientDrawable, on: Boolean) = shape.apply { setStroke(dp(if (on) 3 else 1), if (on) Color.WHITE else Skin.now.edge) }
        fun word(label: String, on: Boolean, value: String?) = row.addView(Ui.text(context, label, 13f, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            contentDescription = "$name $label"
            background = ring(Ui.rounded(Ui.FIELD, dp(18).toFloat()), on)
            setOnClickListener { picked(value) }
        }, LinearLayout.LayoutParams(Ui.WRAP, dp(36)).apply { marginEnd = dp(10) })
        word("Auto", now == null, null)
        if (part == ClockPart.FONDO) word("Sin fondo", now == ClockPart.NONE, ClockPart.NONE)
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.l_palette)
            setColorFilter(if (own == null || Color.luminance(own) < 0.3f) Color.WHITE else Ui.DARK)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "$name elegir otro color"
            background = ring(Ui.rounded(own ?: Ui.FIELD, dp(18).toFloat()), own != null)
            setOnClickListener {
                // Este panel se esconde mientras se elige, así no asoma por detrás.
                parent.hide()
                ColorPicker.show(activity, "Color: ${part.title.lowercase()}", part.color(prefs) ?: Ui.PINK) { picked(ClockPart.write(it)) }.setOnDismissListener { if (!activity.isDestroyed) parent.show() }
            }
        }, LinearLayout.LayoutParams(dp(52), dp(36)).apply { marginEnd = dp(10) })
        IconTone.entries.forEach { tone ->
            row.addView(View(context).apply {
                background = ring(Ui.rounded(tone.color(prefs.world), dp(18).toFloat()), now == tone.name)
                contentDescription = "$name ${tone.title}"
                setOnClickListener { picked(tone.name) }
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
        }
        isHorizontalScrollBarEnabled = false
        addView(row)
        setOnScrollChangeListener { _, x, _, _, _ -> scroll[0] = x }
        val x = scroll[0]
        post { scrollTo(x, 0) }
    }
}
