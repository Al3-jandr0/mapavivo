package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** El clima: cómo está, las próximas horas, la semana y cómo se ve en el mapa. */
object WeatherSheet {
    private val ES = Locale("es")
    private val SAMPLES = listOf(Sky.LLUVIA, Sky.TORMENTA, Sky.NUBLADO, Sky.NEBLINA, Sky.NIEVE, Sky.LLOVIZNA, Sky.ALGO_NUBLADO)

    fun show(activity: Activity): Dialog {
        val prefs = Prefs(activity)
        fun dp(value: Int) = Ui.dp(activity, value)
        fun gap(top: Int) = MiniUi.below(activity, top)
        val content = MiniUi.column(activity)
        var close = {}
        var fixing = false
        var again = {}
        fun glyph(id: Int, color: Int = Color.WHITE) = ImageView(activity).apply { setImageResource(id); setColorFilter(color) }

        fun data() {
            val last = Weather.last(activity)
            val time = System.currentTimeMillis()
            val now = last?.now(time)?.let { Weather.now(activity, prefs) ?: it }
            val fixed = Weather.fixed(prefs)
            if (last == null || now == null) {
                content.addView(Ui.text(activity, when {
                    prefs.lastFix() == null -> "Falta tu ubicación para saber el clima."
                    Weather.busy -> "Buscando el clima…"
                    else -> "No se pudo traer el clima. Fijate si tenés internet."
                }, 15f, Ui.MUTED), gap(6))
                return
            }
            content.addView(MiniUi.row(activity).apply {
                addView(glyph(now.sky.glyph(now.day), Ui.PINK), LinearLayout.LayoutParams(dp(52), dp(52)))
                addView(MiniUi.title(activity, "${now.temp}°", 54f), LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP).apply { marginStart = dp(14) })
                addView(MiniUi.column(activity).apply {
                    addView(Ui.text(activity, now.sky.title, 18f, bold = true))
                    last.days.firstOrNull()?.let { addView(Ui.text(activity, "Máx ${it.max}° · Mín ${it.min}°", 14f, Ui.MUTED)) }
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(14) })
            }, gap(2))
            if (fixed != null) content.addView(Ui.text(activity, "Lo corregiste vos. En 2 horas vuelve solo al pronóstico.", 13f, Ui.MUTED), gap(8))
            if (!fixing) content.addView(Ui.wideButton(activity, "No está así", Ui.FIELD, Color.WHITE) { fixing = true; again() }, gap(12))
            else {
                content.addView(Ui.iconText(activity, "¿Cómo está afuera?", 14f, Ui.MUTED), gap(12))
                val skies = listOf(Sky.DESPEJADO, Sky.ALGO_NUBLADO, Sky.NUBLADO, Sky.LLOVIZNA, Sky.LLUVIA, Sky.TORMENTA, Sky.NEBLINA, Sky.NIEVE)
                content.addView(Ui.chips(activity, listOf("Pronóstico") + skies.map { it.title }, if (fixed == null) 0 else skies.indexOf(fixed) + 1) { fixing = false; Weather.fix(prefs, if (it == 0) null else skies[it - 1]); again() }, gap(8))
            }
            content.addView(LinearLayout(activity).apply {
                fun part(id: Int, value: String, name: String) = addView(MiniUi.row(activity).apply {
                    addView(glyph(id, Ui.MUTED), LinearLayout.LayoutParams(dp(20), dp(20)))
                    addView(MiniUi.column(activity).apply {
                        addView(Ui.text(activity, value, 15f, bold = true))
                        addView(Ui.text(activity, name, 12f, Ui.MUTED))
                    }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(8) })
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                part(R.drawable.l_thermometer, "${last.feels}°", "Sensación")
                part(R.drawable.l_droplet, "${last.humidity} %", "Humedad")
                part(R.drawable.l_wind, "${last.wind} km/h", "Viento")
            }, gap(14))
            content.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(LinearLayout(activity).apply {
                    last.next(time, 24).forEachIndexed { i, hour ->
                        addView(MiniUi.column(activity).apply {
                            gravity = Gravity.CENTER_HORIZONTAL
                            addView(Ui.text(activity, if (i == 0) "Ahora" else hour.label, 12f, Ui.MUTED))
                            addView(glyph((if (i == 0) now else hour).sky.glyph(hour.day)), LinearLayout.LayoutParams(dp(24), dp(24)).apply { topMargin = dp(6); bottomMargin = dp(4) })
                            addView(Ui.text(activity, "${if (i == 0) now.temp else hour.temp}°", 15f, bold = true))
                            addView(Ui.text(activity, if (hour.rain >= 10) "${hour.rain} %" else "", 11f, Ui.PINK))
                        }, LinearLayout.LayoutParams(dp(50), Ui.WRAP))
                    }
                })
            }, gap(18))
            val low = last.days.minOf { it.min }
            val high = last.days.maxOf { it.max }
            last.days.filter { !it.date.isBefore(LocalDate.now()) }.forEachIndexed { i, day ->
                content.addView(MiniUi.row(activity).apply {
                    val name = if (i == 0 && day.date == LocalDate.now()) "Hoy" else day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, ES).trimEnd('.').replaceFirstChar { it.uppercase() }
                    addView(Ui.text(activity, name, 15f, bold = true), LinearLayout.LayoutParams(dp(48), Ui.WRAP))
                    addView(glyph(day.sky.glyph), LinearLayout.LayoutParams(dp(24), dp(24)))
                    addView(Ui.text(activity, if (day.rain >= 10) "${day.rain} %" else "", 12f, Ui.PINK).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(50), Ui.WRAP))
                    addView(Ui.text(activity, "${day.min}°", 15f, Ui.MUTED).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(34), Ui.WRAP))
                    addView(TempBar(activity, low, high, day.min, day.max), LinearLayout.LayoutParams(0, dp(6), 1f).apply { marginStart = dp(10); marginEnd = dp(10) })
                    addView(Ui.text(activity, "${day.max}°", 15f, bold = true), LinearLayout.LayoutParams(dp(34), Ui.WRAP))
                    contentDescription = "$name: ${day.sky.title}, de ${day.min} a ${day.max} grados"
                }, gap(if (i == 0) 16 else 10))
            }
        }

        fun toggle(label: String, value: Boolean, change: (Boolean) -> Unit) = Switch(activity).skin().apply {
            text = label
            Ui.lead(this, text)
            textSize = 16f
            setTextColor(Color.WHITE)
            minHeight = dp(50)
            isChecked = value
            setOnCheckedChangeListener { _, on -> change(on) }
        }

        fun paint() {
            content.removeAllViews()
            if (!prefs.weather) {
                content.addView(Ui.text(activity, "Muestra la temperatura junto al reloj, y el mapa se nubla o se llueve según el pronóstico de donde estás.", 14f, Ui.MUTED), gap(4))
                return
            }
            data()
            content.addView(toggle("Temperatura junto al reloj", prefs.weatherClock) { prefs.weatherClock = it }, gap(16))
            content.addView(toggle("Clima sobre el mapa", prefs.weatherMap) { prefs.weatherMap = it; paint() })
            if (prefs.weatherMap) {
                content.addView(Ui.wideButton(activity, "Ver cómo queda", Ui.FIELD, Color.WHITE) { close(); samples(activity) }, gap(8))
            }
            content.addView(Ui.text(activity, "Pronóstico de Open-Meteo.com (CC BY 4.0). Es un cálculo de varios modelos, no una medición: puede errar. Recibe tu ubicación aproximada, sin tu nombre.", 11f, Ui.MUTED), gap(16))
        }

        again = { paint() }
        Weather.refresh(activity)
        val watcher = { paint() }
        val dialog = Ui.sheet(activity, "Clima", 0.66f, dim = false) { dialog, box ->
            close = { dialog.dismiss() }
            box.addView(toggle("Mostrar el clima", prefs.weather) { prefs.weather = it; Weather.refresh(activity); paint() })
            box.addView(content)
            paint()
        }
        Weather.watch(watcher)
        dialog.setOnDismissListener { Weather.unwatch(watcher) }
        return dialog
    }

    /** Un panel bajo, con el mapa a la vista: cada cielo y cuánto se nota. */
    private fun samples(activity: Activity) {
        val prefs = Prefs(activity)
        Ui.sheet(activity, "Ver cómo queda", 0.4f, dim = false) { _, box ->
            box.addView(Ui.chips(activity, listOf("Real") + SAMPLES.map { it.title }, 1) { Weather.preview = if (it == 0) null else SAMPLES[it - 1] })
            box.addView(Ui.slider(activity, "Cuánto se nota", Prefs.MIN_WEATHER, 1f, prefs.weatherForce) { prefs.weatherForce = it }, MiniUi.below(activity, 14))
        }.setOnDismissListener { Weather.preview = null }
        Weather.preview = SAMPLES[0]
    }
}

/** La mínima y la máxima de un día sobre las de toda la semana. */
private class TempBar(context: android.content.Context, private val low: Int, private val high: Int, private val from: Int, private val to: Int) : android.view.View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: android.graphics.Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val span = (high - low).coerceAtLeast(1)
        paint.color = Ui.FIELD
        canvas.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, paint)
        paint.color = Ui.PINK
        val left = w * (from - low) / span
        canvas.drawRoundRect(left, 0f, maxOf(w * (to - low) / span, left + h), h, h / 2, h / 2, paint)
    }
}
