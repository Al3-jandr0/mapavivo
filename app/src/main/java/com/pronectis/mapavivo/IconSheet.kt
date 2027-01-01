package com.pronectis.mapavivo

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import kotlin.concurrent.thread

/** Estilo y colores de todos los íconos juntos. Sirve igual desde el inicio y desde los ajustes de la app. */
object IconSheet {
    /** Fila de colores con "Auto" adelante. [scroll] guarda por dónde iba, para que no salte al repintar. */
    fun tones(activity: Activity, name: String, now: IconTone?, scroll: IntArray, picked: (IconTone?) -> Unit) = LinearLayout(activity).apply {
        fun dp(value: Int) = Ui.dp(activity, value)
        val world = Prefs(activity).world
        orientation = LinearLayout.VERTICAL
        addView(Ui.text(context, name, 13f, Ui.MUTED, bold = true))
        val row = LinearLayout(context)
        fun ring(on: Boolean) = if (on) Color.WHITE else Skin.now.edge
        row.addView(Ui.text(context, "Auto", 13f, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "$name automático"
            background = Ui.rounded(Ui.FIELD, dp(18).toFloat()).apply { setStroke(dp(if (now == null) 3 else 1), ring(now == null)) }
            setOnClickListener { picked(null) }
        }, LinearLayout.LayoutParams(dp(60), dp(36)).apply { marginEnd = dp(10) })
        IconTone.entries.forEach { tone ->
            row.addView(View(context).apply {
                background = Ui.rounded(tone.color(world), dp(18).toFloat()).apply { setStroke(dp(if (now == tone) 3 else 1), ring(now == tone)) }
                contentDescription = "$name ${tone.title}"
                setOnClickListener { picked(tone) }
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
        }
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
            setOnScrollChangeListener { _, x, _, _, _ -> scroll[0] = x }
            val x = scroll[0]
            post { scrollTo(x, 0) }
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(8) })
    }

    /** [onlyDrawer]: abre con los colores del botón del cajón, aparte de los demás. */
    fun show(activity: Activity, onlyDrawer: Boolean = false) {
        val prefs = Prefs(activity)
        val icons = AppIcons(activity)
        fun dp(value: Int) = Ui.dp(activity, value)
        fun below(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }
        Ui.sheet(activity, "Íconos de las apps", 0.6f, dim = false) { _, box ->
            val sample = LinearLayout(activity)
            val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            var shown = emptyList<App>()
            var alone = onlyDrawer
            val inkScroll = IntArray(1)
            val backScroll = IntArray(1)
            fun preview() {
                icons.reset()
                sample.removeAllViews()
                shown.forEach { app ->
                    sample.addView(ImageView(activity).apply { setImageDrawable(icons.of(app, shown)); contentDescription = app.label }, LinearLayout.LayoutParams(0, dp(38), 1f))
                }
                val (back, front) = icons.drawerColors()
                sample.addView(FrameLayout(activity).apply {
                    addView(ImageView(activity).apply {
                        setImageResource(R.drawable.ic_apps)
                        setColorFilter(front)
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        background = Ui.rounded(back, dp(19).toFloat())
                        contentDescription = "Botón de todas las apps"
                    }, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
                }, LinearLayout.LayoutParams(0, dp(38), 1f))
            }
            fun paint() {
                content.removeAllViews()
                preview()
                content.addView(Ui.chips(activity, listOf("Todos", "Solo el cajón de apps"), if (alone) 1 else 0) { alone = it == 1; paint() })
                if (alone) {
                    val own = icons.drawer
                    content.addView(tones(activity, "Color del ícono", own.ink, inkScroll) { icons.drawer = own.copy(ink = it); paint() }, below(16))
                    content.addView(tones(activity, "Color del fondo", own.tone, backScroll) { icons.drawer = own.copy(tone = it); paint() }, below(14))
                    return
                }
                // Un fondo elegido a mano le gana al del estilo, así que ninguno queda marcado.
                content.addView(Ui.chips(activity, IconStyle.entries.map { it.title }, if (prefs.iconBack == null) prefs.iconStyle.ordinal else -1) {
                    icons.paintAll(prefs.iconInk, null)
                    prefs.iconStyle = IconStyle.entries[it]
                    paint()
                }, below(10))
                content.addView(tones(activity, "Color del ícono", prefs.iconInk, inkScroll) { icons.paintAll(it, prefs.iconBack); paint() }, below(16))
                content.addView(tones(activity, "Color del fondo", prefs.iconBack, backScroll) { icons.paintAll(prefs.iconInk, it); paint() }, below(14))
            }
            box.addView(sample, LinearLayout.LayoutParams(Ui.MATCH, dp(38)).apply { bottomMargin = dp(14) })
            paint()
            box.addView(content, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
            box.addView(Switch(activity).skin().apply {
                text = "También en la lista de todas las apps"
                Ui.lead(this, text)
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = dp(56)
                isChecked = prefs.iconsInList
                setOnCheckedChangeListener { _, on -> prefs.iconsInList = on }
            }, below(8))
            box.addView(Ui.text(activity, "Estos colores son para la paleta ${prefs.world.title}.", 13f, Ui.MUTED))
            thread {
                val apps = Apps(activity)
                val side = apps.side(apps.load())
                activity.runOnUiThread { if (!activity.isDestroyed) { shown = side; preview() } }
            }
        }
    }
}
