package com.pronectis.mapavivo

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import org.maplibre.android.maps.MapLibreMap
import java.util.Locale

/** Niebla de guerra: cuánto se conoce, prenderla o apagarla y cuánto tapa. */
object FogSheet {
    private fun km2(area: Double) = (if (area < 10) "%.2f" else "%,.0f").format(Locale.forLanguageTag("es-AR"), area)

    /** Cuánto se conoce del barrio, con un anillo como el de las estadísticas. */
    fun card(activity: Activity, back: Int, tap: () -> Unit): View = MiniUi.row(activity).apply {
        val near = Fog.near(activity)
        background = Ui.pressable(back, 0f)
        setPadding(Ui.dp(activity, 16), Ui.dp(activity, 14), Ui.dp(activity, 14), Ui.dp(activity, 14))
        addView(MiniUi.column(activity).apply {
            addView(Ui.text(activity, "Tu barrio", 18f, bold = true))
            addView(Ui.text(activity, near?.let { "Conocés el ${Fog.percent(it)}" } ?: "Anotá tu casa para medirlo", 16f))
            addView(Ui.text(activity, "${km2(Fog.area(activity))} km² destapados en total", 13f, MiniUi.SUB), MiniUi.below(activity, 2))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        addView(LevelRing(activity, R.drawable.l_footprints, near ?: 0f, MiniUi.ORANGE), LinearLayout.LayoutParams(Ui.dp(activity, 74), Ui.dp(activity, 74)))
        contentDescription = "Exploración"
        isFocusable = true
        setOnClickListener { tap() }
    }

    /** [map] es el que se ve detrás, para mostrar el cambio en el momento. */
    fun show(activity: Activity, map: MapLibreMap?, changed: () -> Unit = {}) {
        val prefs = Prefs(activity)
        var density = prefs.fogDensity
        Ui.sheet(activity, "Niebla de guerra", 0.62f, dim = false) { dialog, box ->
            fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, top) }
            box.addView(LinearLayout(activity).apply {
                fun part(value: String, name: String) = addView(MiniUi.stat(activity, value, name, 32f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                part(Fog.near(activity)?.let(Fog::percent) ?: "–", "del barrio (1 km)")
                part(Fog.near(activity, Fog.FAR)?.let(Fog::percent) ?: "–", "de la zona (3 km)")
                part(km2(Fog.area(activity)), "km² en total")
            })
            val hint = when {
                activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED -> "Falta el permiso de ubicación precisa: sin eso no se destapa."
                Fog.near(activity) == null -> "Guardá un lugar de tipo Casa para medir tu barrio."
                else -> "Se destapa a pie o en bici, con el mapa a la vista o una salida de Entrenar en marcha."
            }
            box.addView(Ui.text(activity, hint, 13f, Ui.MUTED), gap(10))
            val slider = Ui.slider(activity, "Cuánto tapa", Prefs.MIN_FOG, Prefs.MAX_FOG, density) { density = it; Fog.thin(map?.style, it) }
            box.addView(Switch(activity).skin().apply {
                text = "Tapar lo que no conozco"
                Ui.lead(this, text)
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = Ui.dp(activity, 54)
                isChecked = prefs.fog
                setOnCheckedChangeListener { _, on -> prefs.fog = on; slider.visibility = if (on) View.VISIBLE else View.GONE; changed() }
            }, gap(6))
            slider.visibility = if (prefs.fog) View.VISIBLE else View.GONE
            box.addView(slider, gap(4))
            box.addView(Ui.wideButton(activity, "Volver a tapar todo", Ui.FIELD, Color.WHITE) {
                AlertDialog.Builder(activity).setTitle("¿Volver a tapar todo?").setMessage("Se borra lo que destapaste y no se puede recuperar. El respeto que ganaste queda.")
                    .setPositiveButton("Tapar todo") { _, _ ->
                        Fog.clear(activity)
                        prefs.fogDensity = density // También avisa al mapa y al fondo que hay que dibujar de nuevo.
                        dialog.dismiss()
                        changed()
                    }.setNegativeButton("Cancelar", null).show()
            }, gap(10))
        }.setOnDismissListener { if (density != prefs.fogDensity) { prefs.fogDensity = density; changed() } }
    }
}
