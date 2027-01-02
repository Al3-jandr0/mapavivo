package com.pronectis.mapavivo

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/** Tutorial: el recorrido por el inicio y, parte por parte, cómo sacarle el jugo a la app. */
class GuideActivity : Activity() {
    private class Part(val glyph: Int, val title: String, val tips: List<Pair<Int, String>>, val button: String, val open: (Activity) -> Intent)

    private val parts = listOf(
        Part(R.drawable.l_pin, "Lugares", listOf(
            R.drawable.l_pin to "Mantené apretado el mapa para guardar tu casa, el trabajo o lo de un amigo.",
            R.drawable.l_store to "Tocá un negocio para ver sus datos, cómo llegar o crear una misión ahí.",
        ), "Ver mis lugares") { panel(it, SettingsActivity.PLACES) },
        Part(R.drawable.l_flag, "Misiones", listOf(
            R.drawable.l_plus to "Anotá tus pendientes con el botón +. Con un lugar, también aparecen en el mapa.",
            R.drawable.l_repeat to "Lo que hacés siempre va como rutina: elegís los días y vuelve sola.",
            R.drawable.l_star to "Cumplir suma respeto. Si dejás atrasar las tareas, aparecen estrellas.",
        ), "Abrir Misiones") { MiniApp.MISIONES.intent(it) },
        Part(R.drawable.l_run, "Entrenar", listOf(
            R.drawable.l_bulb to "En Gimnasio, Sugerirme uno te arma el entrenamiento según lo que falta trabajar.",
            R.drawable.l_dumbbell to "Anotá peso y repeticiones: la próxima vez ves lo que hiciste.",
            R.drawable.l_footprints to "En Salidas se registra el recorrido, también con la pantalla apagada.",
        ), "Abrir Entrenar") { MiniApp.ENTRENAR.intent(it) },
        Part(R.drawable.l_user, "Ficha", listOf(
            R.drawable.l_pencil to "Poné tu foto, tu profesión y lo que te gusta.",
            R.drawable.l_chart_line to "Tus niveles suben con lo que hacés. También podés seguir tu peso y tus medidas.",
        ), "Abrir Ficha") { MiniApp.FICHA.intent(it) },
        Part(R.drawable.l_clock, "Reloj", listOf(
            R.drawable.l_alarm_clock to "Alarmas, temporizador y cronómetro. Se abre tocando la hora del inicio.",
            R.drawable.l_sliders to "Mantené apretada la hora para cambiar el tipo de reloj, su tamaño y de qué lado va.",
        ), "Abrir Reloj") { MiniApp.RELOJ.intent(it) },
        Part(R.drawable.l_note, "Notas", listOf(
            R.drawable.l_list_checks to "Texto suelto o una lista para tildar. Se guardan solas.",
            R.drawable.l_flag to "Con la bandera, una nota pasa a ser misión.",
        ), "Abrir Notas") { MiniApp.NOTAS.intent(it) },
        Part(R.drawable.l_bus, "Subte y colectivos", listOf(
            R.drawable.l_train_front to "El botón del subte, en el inicio, muestra u oculta las líneas.",
            R.drawable.l_search to "El del colectivo busca una línea y te lleva a la parada más cercana.",
        ), "Buscar una línea") { panel(it, SettingsActivity.LINES) },
        Part(R.drawable.l_cloud, "Niebla de guerra", listOf(
            R.drawable.l_footprints to "Viene apagada. Al prenderla, el mapa se tapa. Cada sección que pisás a pie o en bici se destapa entera, con el mapa a la vista o una salida en marcha.",
            R.drawable.l_pencil to "Marcá las secciones que ya conocés: las tocás o las pintás, también en otra ciudad.",
            R.drawable.l_star to "Cada sección nueva suma respeto. Con Casa anotada, ves cuánto conocés de tu barrio.",
        ), "Ver lo que conozco") { panel(it, SettingsActivity.FOG) },
        Part(R.drawable.l_cloud_rain, "Clima", listOf(
            R.drawable.l_thermometer to "La temperatura va junto al reloj. Tocala para ver las próximas horas y la semana.",
            R.drawable.l_sparkles to "El mapa se nubla o se llueve según el tiempo real. Ahí mismo elegís cuánto se nota y probás cómo queda cada uno.",
        ), "Ver el clima") { panel(it, SettingsActivity.WEATHER) },
        Part(R.drawable.l_bell, "Avisos y música", listOf(
            R.drawable.l_bell to "Las apps con avisos llevan una marca, en el inicio y en la lista. Puede ser un punto o el número.",
            R.drawable.l_music to "Cuando suena algo, la canción aparece sobre el mapa con sus controles. Tocala para abrir el reproductor.",
            R.drawable.l_shield to "Android pide un permiso para leer los avisos. Mapa Vivo solo los cuenta.",
        ), "Avisos y música") { panel(it, SettingsActivity.NOTICES) },
        Part(R.drawable.l_palette, "Estilos", listOf(
            R.drawable.l_cloud_sun to "Con Cambiar según la hora, el mapa pasa solo de día a atardecer y noche.",
            R.drawable.l_sliders to "Personalizar cambia cada color y elige qué se ve: calles, edificios, nombres.",
        ), "Elegir un estilo") { panel(it, SettingsActivity.STYLES) },
        Part(R.drawable.l_volume_2, "Sonidos", listOf(
            R.drawable.l_gamepad_2 to "Cada paleta suena como su juego. También podés dejar fijo el que más te guste.",
            R.drawable.l_sliders to "Siguen el volumen multimedia del teléfono. Ahí también los bajás y elegís si suenan los botones. Con el teléfono en silencio no suena nada.",
        ), "Escuchar los sonidos") { panel(it, SettingsActivity.SOUNDS) },
        Part(R.drawable.l_grid, "Apps e íconos", listOf(
            R.drawable.l_palette to "Cada paleta trae sus propios íconos. Podés ponerle los de otro juego y cambiarles el color.",
            R.drawable.l_plus to "En la lista de apps, mantené apretada una para ponerla en el inicio.",
            R.drawable.l_move to "Mantené apretado el mapa y tocá Apps: elegís el orden, el tamaño y dónde van los botones de cámara y transporte.",
        ), "Cambiar los íconos") { panel(it, SettingsActivity.ICONS) },
        Part(R.drawable.l_download, "Sin internet y copia", listOf(
            R.drawable.l_map to "Descargá tu zona para ver el mapa sin conexión.",
            R.drawable.l_save to "Guardá una copia antes de cambiar de teléfono o desinstalar la app.",
        ), "Descargar mi zona") { panel(it, SettingsActivity.OFFLINE) },
    )
    private var opened = -1
    private lateinit var box: LinearLayout

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        opened = savedInstanceState?.getInt("abierta", -1) ?: -1
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(MiniUi.NAVY); addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(20) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
        paint()
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putInt("abierta", opened) }

    private fun paint() {
        box.removeAllViews()
        box.addView(MiniUi.title(this, "TUTORIAL", 40f))
        box.addView(MiniUi.item(this, R.drawable.l_play, "Recorrido por el inicio", "Te muestro cada botón, en un minuto", main = true) { HomeActivity.open(this, tour = true) }, MiniUi.below(this, 18))
        parts.forEachIndexed { i, part ->
            box.addView(MiniUi.column(this).apply {
                setBackgroundColor(MiniUi.FIELD)
                addView(MiniUi.row(context).apply {
                    background = Ui.pressable(MiniUi.FIELD, 0f)
                    setPadding(dp(12), dp(11), dp(14), dp(11))
                    contentDescription = part.title
                    addView(MiniUi.square(context, part.glyph, 40, MiniUi.NAVY, android.graphics.Color.WHITE), LinearLayout.LayoutParams(dp(40), dp(40)))
                    addView(Ui.text(context, part.title, 16f, bold = true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
                    addView(ImageView(context).apply { setImageResource(R.drawable.l_chevron_down); setColorFilter(MiniUi.SUB); rotation = if (i == opened) 180f else 0f }, LinearLayout.LayoutParams(dp(22), dp(22)))
                    setOnClickListener { opened = if (opened == i) -1 else i; paint() }
                })
                if (i == opened) addView(MiniUi.column(context).apply {
                    setPadding(dp(16), dp(2), dp(16), dp(16))
                    part.tips.forEach { (glyph, tip) ->
                        addView(MiniUi.row(context).apply {
                            addView(ImageView(context).apply { setImageResource(glyph); setColorFilter(MiniUi.PINK) }, LinearLayout.LayoutParams(dp(22), dp(22)))
                            addView(Ui.text(context, tip, 15f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(14) })
                        }, MiniUi.below(context, 10))
                    }
                    addView(MiniUi.button(context, part.button, main = true) { startActivity(part.open(this@GuideActivity)) }, MiniUi.below(context, 16))
                })
            }, MiniUi.below(this, 10))
        }
        box.addView(MiniUi.button(this, "Primeros pasos", main = false) { startActivity(Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, MiniUi.below(this, 18))
    }

    private companion object {
        fun panel(activity: Activity, name: String): Intent = Intent(activity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PANEL, name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
