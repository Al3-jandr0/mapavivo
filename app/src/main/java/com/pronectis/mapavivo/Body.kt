package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate

/** Una medida del cuerpo. [usual] es con lo que arranca el casillero la primera vez. */
enum class Size(val title: String, val unit: String, val range: ClosedFloatingPointRange<Float>, val usual: Float, val glyph: Int) {
    PESO("Peso", "kg", Profile.WEIGHT, Kcal.USUAL, R.drawable.l_weight),
    ALTURA("Altura", "cm", 100f..230f, 170f, R.drawable.l_move_vertical),
    GRASA("Grasa", "%", 3f..60f, 20f, R.drawable.l_percent),
    PECHO("Pecho", "cm", 50f..180f, 95f, R.drawable.l_shirt),
    CINTURA("Cintura", "cm", 40f..200f, 85f, R.drawable.l_ruler),
    CADERA("Cadera", "cm", 50f..200f, 95f, R.drawable.l_person_standing),
    BRAZO("Brazo", "cm", 15f..70f, 32f, R.drawable.l_biceps_flexed),
    PIERNA("Pierna", "cm", 25f..110f, 55f, R.drawable.l_footprints),
    PULSO("Pulso", "lat/min", 30f..200f, 65f, R.drawable.l_heart_pulse),
}

/** Las medidas que se fueron anotando, una por día. Van con la ficha y quedan en el teléfono. */
class Body(private val context: Context) {
    private val sp = context.getSharedPreferences("ficha", Context.MODE_PRIVATE)

    private fun all(): JSONObject = try { JSONObject(sp.getString(KEY, null) ?: "{}") } catch (_: JSONException) { JSONObject() }

    /** De la más vieja a la más nueva. */
    fun of(size: Size): List<Pair<LocalDate, Float>> = try { read(all(), size) } catch (_: JSONException) { emptyList() }.ifEmpty {
        // El peso cargado antes de que existieran las medidas.
        val kg = Player(context).profile.kg
        if (size == Size.PESO && kg > 0) listOf(LocalDate.now() to kg) else emptyList()
    }

    private fun save(size: Size, list: List<Pair<LocalDate, Float>>) {
        sp.edit().putString(KEY, all().put(size.name, JSONArray(list.map { (day, value) -> JSONArray().put(day.toEpochDay()).put(value.toDouble()) })).toString()).apply()
    }

    fun put(size: Size, value: Float, day: LocalDate = LocalDate.now()) {
        save(size, (of(size).filter { it.first != day } + (day to value)).sortedBy { it.first })
        weigh(size)
    }

    fun remove(size: Size, day: LocalDate) {
        save(size, of(size).filter { it.first != day })
        weigh(size)
    }

    /** El último peso es el que se usa para las calorías. */
    private fun weigh(size: Size) {
        if (size != Size.PESO) return
        val last = try { read(all(), size).lastOrNull()?.second } catch (_: JSONException) { null } ?: 0f
        Player(context).run { if (profile.kg != last) profile = profile.copy(kg = last) }
    }

    companion object {
        const val KEY = "cuerpo"

        private fun read(data: JSONObject, size: Size) = data.optJSONArray(size.name)?.let { a ->
            (0 until a.length()).map { i -> a.getJSONArray(i).let { LocalDate.ofEpochDay(it.getLong(0)) to it.getDouble(1).toFloat() } }.filter { it.second in size.range }.sortedBy { it.first }
        }.orEmpty()

        fun check(text: String) = JSONObject(text).let { data -> Size.entries.forEach { read(data, it) } }

        /** "+1,5 kg", con el signo menos de verdad. */
        private fun change(size: Size, value: Float) = (if (value > 0) "+" else if (value < 0) "−" else "±") + Fmt.kg(Math.round(kotlin.math.abs(value) * 10) / 10f) + " " + size.unit

        /** Las medidas en la ficha, de a tres. */
        fun paint(activity: Activity, box: LinearLayout, changed: () -> Unit) {
            fun dp(value: Int) = Ui.dp(activity, value)
            val body = Body(activity)
            box.addView(MiniUi.label(activity, "Mi cuerpo"), MiniUi.below(activity, 28))
            Size.entries.chunked(3).forEach { three ->
                box.addView(LinearLayout(activity).apply {
                    three.forEachIndexed { i, size ->
                        val list = body.of(size)
                        val last = list.lastOrNull()?.second
                        addView(MiniUi.column(context).apply {
                            background = Ui.pressable(MiniUi.FIELD, 0f)
                            setPadding(dp(10), dp(10), dp(6), dp(10))
                            isFocusable = true
                            contentDescription = size.title + ": " + (last?.let { "${Fmt.kg(it)} ${size.unit}" } ?: "sin anotar")
                            addView(MiniUi.row(context).apply {
                                addView(ImageView(context).apply { setImageResource(size.glyph); setColorFilter(MiniUi.SOFT_PINK) }, LinearLayout.LayoutParams(dp(16), dp(16)))
                                addView(Ui.text(context, size.title, 13f, MiniUi.SUB).apply { maxLines = 1; setPadding(dp(6), 0, 0, 0) })
                            })
                            addView(MiniUi.row(context).apply {
                                gravity = Gravity.BOTTOM
                                if (last == null) addView(ImageView(context).apply { setImageResource(R.drawable.l_plus); setColorFilter(MiniUi.LILAC) }, LinearLayout.LayoutParams(dp(22), dp(28)))
                                else {
                                    addView(MiniUi.title(context, Fmt.kg(last), 26f))
                                    addView(Ui.text(context, size.unit, 11f, MiniUi.SUB).apply { maxLines = 1; setPadding(dp(3), 0, 0, dp(1)) })
                                }
                            }, MiniUi.below(context, 6))
                            setOnClickListener { if (last == null) ask(activity, size, changed) else open(activity, size, changed) }
                        }, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (i > 0) marginStart = dp(8) })
                    }
                }, MiniUi.below(activity, 8))
            }
        }

        private fun ask(activity: Activity, size: Size, done: () -> Unit) = Body(activity).let { body ->
            GymSheets.number(activity, "${size.title} (${size.unit})", body.of(size).lastOrNull()?.second ?: size.usual, size.range, decimals = size != Size.PULSO) { body.put(size, it); done() }
        }

        private fun open(activity: Activity, size: Size, changed: () -> Unit) {
            Ui.sheet(activity, size.title, 0.75f, dim = true, head = Ui.iconText(activity, size.title, 20f, bold = true).apply { glyph = size.glyph }) { dialog, sheet ->
                val body = Body(activity)
                val list = body.of(size)
                fun again() { dialog.dismiss(); changed(); if (body.of(size).isNotEmpty()) open(activity, size, changed) }
                sheet.addView(MiniUi.title(activity, "${Fmt.kg(list.last().second)} ${size.unit}", 40f))
                if (list.size > 1) {
                    sheet.addView(Ui.text(activity, "${change(size, list.last().second - list.first().second)} desde el ${list.first().first.format(Chart.DAY)}", 14f, Ui.MUTED), MiniUi.below(activity, 2))
                    sheet.addView(LineChart(activity, list, Ui.SHEET) { "${Fmt.kg(it)} ${size.unit}" }, MiniUi.below(activity, 12, Ui.dp(activity, 170)))
                }
                sheet.addView(Ui.wideButton(activity, "Anotar hoy", Ui.PINK, Ui.DARK) { ask(activity, size) { again() } }, MiniUi.below(activity, 14))
                list.reversed().take(30).forEach { (day, value) ->
                    sheet.addView(MiniUi.row(activity).apply {
                        addView(Ui.text(context, day.format(Chart.DAY), 14f, Ui.MUTED), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                        addView(Ui.text(context, "${Fmt.kg(value)} ${size.unit}", 15f, Color.WHITE))
                        addView(MiniUi.icon(context, R.drawable.l_x, "Borrar ${day.format(Chart.DAY)}", Ui.MUTED) { body.remove(size, day); again() }.apply { background = null })
                    })
                }
            }
        }
    }
}
