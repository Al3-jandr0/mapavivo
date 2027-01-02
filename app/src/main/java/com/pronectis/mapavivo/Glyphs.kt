package com.pronectis.mapavivo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.widget.TextView

/** Qué dibujo acompaña a cada palabra de la app. Está todo acá para que lo mismo se vea siempre igual. */
object Glyphs {
    /** Se busca el nombre entero; los que terminan en * valen para lo que empieza así. */
    private val map: Map<String, Int> = listOf(
        // Primeros pasos y tutorial
        R.drawable.l_play to "ver cómo se usa",
        // Orden del inicio
        R.drawable.l_left to "izquierda",
        R.drawable.l_right to "derecha",
        R.drawable.l_arrow_up to "arriba",
        R.drawable.l_arrow_down to "abajo",
        R.drawable.l_layers to "botones del mapa|plegarlos",
        // Clima
        R.drawable.l_cloud_rain to "clima|mostrar el clima|ver el clima|clima sobre el mapa|lluvia|cuánto se nota",
        R.drawable.l_thermometer to "temperatura junto al reloj",
        R.drawable.l_sparkles to "ver cómo queda",
        R.drawable.l_sun to "real",
        R.drawable.l_cloud_sun to "algo nublado",
        R.drawable.l_cloud to "nublado",
        R.drawable.l_cloud_drizzle to "llovizna",
        R.drawable.l_cloud_lightning to "tormenta",
        R.drawable.l_cloud_fog to "neblina",
        R.drawable.l_snowflake to "nieve",
        // Niebla de guerra
        R.drawable.l_cloud to "tapar lo que no conozco|cuánto tapa|ver lo que conozco|tapar",
        R.drawable.l_pencil to "marcar lo que ya conozco|destapar|destapar secciones",
        R.drawable.l_move to "mover",
        R.drawable.l_navigation to "mi ubicación",
        R.drawable.l_gamepad_2 to "de qué juego",
        R.drawable.l_volume_2 to "sonidos|volumen|escuchar los sonidos",
        R.drawable.l_hand to "también al tocar botones",
        R.drawable.l_footprints to "exploración|barrio (1 km)",
        R.drawable.l_map to "zona (3 km)|km² en total",
        R.drawable.l_rotate_ccw to "volver a tapar todo",
        R.drawable.l_map to "ir al mapa",
        R.drawable.l_navigation to "permitir ubicación|permitir todo el tiempo",
        R.drawable.l_settings to "abrir los permisos|abrir los ajustes de inicio",
        R.drawable.l_rotate_ccw to "probar de nuevo",
        R.drawable.l_clock to "ahora no|abrir reloj",
        R.drawable.l_check to "me quedo con este",
        R.drawable.l_img to "usar como fondo",
        R.drawable.l_list_checks to "primeros pasos",
        R.drawable.l_pin to "ver mis lugares",
        R.drawable.l_flag to "abrir misiones",
        R.drawable.l_run to "abrir entrenar",
        R.drawable.l_note to "abrir notas|nota (piso*|nueva nota",
        R.drawable.l_list_checks to "nueva lista",
        R.drawable.l_plus to "agregar renglón",
        R.drawable.l_user to "abrir perfil",
        R.drawable.l_palette to "elegir un estilo|cambiar los íconos",
        R.drawable.l_download to "descargar mi zona",
        // Acciones
        R.drawable.l_play to "empezar|empezar la historia|para empezar|seguir*|verlo sin cambiar nada|probar con el mapa",
        R.drawable.l_pause to "pausar|en pausa",
        R.drawable.l_flag to "terminar|terminar y guardar|terminás*|misiones|meta|misión cumplida",
        R.drawable.l_save to "guardar|guardar nombre|guardar rutina|guardar una copia|guardar acá|guardar lugar",
        R.drawable.l_check to "listo|hoy|cumplidas",
        R.drawable.l_circle_check to "serie hecha|lo que hiciste|series",
        R.drawable.l_trash to "borrar*|limpiar cumplidas|quitar|descartar*",
        R.drawable.l_x to "cancelar|no, dejarla|frenar|apagar",
        R.drawable.l_plus to "nueva rutina|otra serie|agregar ejercicio|nueva misión|sumar esta zona|otro temporizador|crear*|mes",
        R.drawable.l_rotate_ccw to "volver a cero|volver al original|recuperar una copia|volver a mi inicio de antes|intentar de nuevo|elegirlo otra vez*",
        R.drawable.l_pencil to "editar*|mis datos|nombre|nombre o apodo|una frase tuya|nombre (opcional)|personalizar*",
        R.drawable.l_repeat to "otro|por semana|rutinas|repetir",
        R.drawable.l_copy to "copiar",
        R.drawable.l_clock to "buscar horario y teléfono",
        R.drawable.l_chevron_down to "ver más|ver todo*",
        R.drawable.l_bulb to "ver sugeridas|sugeridas|sugerirme uno|entrenamiento sugerido",
        R.drawable.l_bell to "posponer*|probá de otra forma|nueva alarma|editar alarma",
        R.drawable.l_download to "descargar|mapa sin internet*|copia de seguridad|actualizar",
        R.drawable.l_search to "buscar*",
        R.drawable.l_info to "ver el diagnóstico|diagnóstico*|no lo veo en el inicio",
        // Entrenar
        R.drawable.l_dumbbell to "gimnasio|mis rutinas|fuerza|ejercicios|elegir ejercicio|con qué|mancuernas|peso|peso en kg*|kg movidos|hay una rutina a medias",
        R.drawable.l_run to "correr|salir|salidas|resistencia",
        R.drawable.l_walk to "caminar",
        R.drawable.l_bike to "bici",
        R.drawable.l_history to "historial|lo último que ganaste|la última vez|veces anteriores",
        R.drawable.l_calendar_range to "armar mi semana|semana|esta semana|cuántos días|2 días*|3 días*|4 días*|6 días*",
        R.drawable.l_cal to "fecha de nacimiento|poner mi fecha de nacimiento|nacimiento: día/mes/año|próximas|otro día|por mes|mañana|fecha|días jugados|día jugado|feliz cumpleaños",
        R.drawable.l_person_standing to "músculos esta semana|series de esta semana|qué trabajar|cuerpo completo|músculo",
        R.drawable.l_user to "sin equipo|perfil|espalda|pecho|torso|elegí un músculo*",
        R.drawable.l_biceps_flexed to "brazos|hombros|bíceps|tríceps|empuje|tirón",
        R.drawable.l_footprints to "piernas|cuádriceps|isquios|glúteos|gemelos",
        R.drawable.l_target to "abdomen|lo que falta|para qué|atrasadas",
        R.drawable.l_activity to "aguante",
        R.drawable.l_flame to "kcal|racha",
        R.drawable.l_trophy to "récords|mayor premio|respeto|la mejor",
        R.drawable.l_timer to "tiempo|descanso|cronómetro|segundos*|vuelta|vueltas|minutos|+15 seg",
        R.drawable.l_repeat_2 to "repeticiones*",
        R.drawable.l_ruler to "kilómetros",
        R.drawable.l_gauge to "min por km|en números",
        R.drawable.l_book_open to "cómo se hace*|concentración",
        R.drawable.l_chart_line to "progreso|semana a semana|por ejercicio",
        // Misiones y ficha
        R.drawable.l_clapperboard to "historias",
        R.drawable.l_note to "contratos de la semana",
        R.drawable.l_trophy to "terminadas",
        R.drawable.l_x to "abandonar historia",
        R.drawable.l_rotate_ccw to "volver a poner la misión",
        R.drawable.l_plus to "anotar hoy",
        R.drawable.l_user to "mi cuerpo",
        R.drawable.l_list_checks to "todas|una vez",
        R.drawable.l_circle_slash to "sin fecha|sin lugar",
        R.drawable.l_pin to "barrio o ciudad|marcar en el mapa|otro punto|punto marcado|lugares importantes|guardar en mis lugares|nuevo lugar importante",
        R.drawable.l_briefcase to "profesión o carrera",
        R.drawable.l_heart to "lo que te gusta*|prioridad",
        R.drawable.l_zap to "estadísticas",
        R.drawable.l_users to "carisma|amigos",
        R.drawable.l_map to "calle|ver en google maps|mapa",
        R.drawable.l_home to "refugio|entrar al refugio|usarlo como mi inicio|pantalla de inicio|ir a la pantalla de inicio",
        R.drawable.l_cam to "tu foto|cámara",
        // Reloj
        R.drawable.l_alarm_clock to "alarmas|abrir alarmas y temporizador",
        R.drawable.l_hourglass to "temporizador|contar hacia atrás",
        R.drawable.l_clock to "reloj del inicio|hora|abrir el reloj del teléfono",
        R.drawable.l_volume_2 to "tono",
        R.drawable.l_vibrate to "vibrar",
        R.drawable.l_smartphone to "del teléfono|abrir los fondos del teléfono|mapa vivo ya es tu fondo",
        R.drawable.l_music to "elegir otro|mapa vivo",
        // Ajustes y estilo
        R.drawable.l_bus to "paradas de colectivo en el fondo|colectivos que paran cerca|subte y colectivos",
        R.drawable.l_train_front to "recorridos del subte",
        R.drawable.l_navigation to "parada más cercana*",
        R.drawable.l_search to "no encontré *|escribí el número*",
        R.drawable.l_pin to "cerca de donde está el mapa",
        R.drawable.l_pen_line to "mostrar los nombres|nombres de calles|nombres de zonas y agua",
        R.drawable.l_layers to "edificios|edificios en 3d",
        R.drawable.l_route to "calles",
        R.drawable.g_tree to "parques",
        R.drawable.l_pause to "quieto",
        R.drawable.l_move to "suave",
        R.drawable.l_settings to "ajustes",
        R.drawable.l_users to "contactos|abrir contactos|nuevo contacto|editar contacto|de la agenda",
        R.drawable.l_phone to "teléfono",
        R.drawable.l_home to "marcar su casa|cambiar la casa|casa de*",
        R.drawable.l_trash to "borrar contacto|quitar la casa",
        R.drawable.l_map to "ver en el mapa",
        R.drawable.l_pin to "dirección*",
        R.drawable.l_wrench to "avanzada",
        R.drawable.l_layers to "fondo",
        R.drawable.l_book_open to "tutorial",
        R.drawable.l_cloud to "cómo está afuera?|pronóstico",
        R.drawable.l_pencil to "no está así",
        R.drawable.l_palette to "elegí un estilo|personalizar este estilo|íconos de las apps|paleta|color del ícono|color del fondo|colores*|color:*",
        R.drawable.l_cloud_sun to "cambiar la paleta sola|cambiar según la hora|paletas según la hora",
        R.drawable.l_store to "negocios en el mapa|negocios y lugares públicos",
        R.drawable.l_grid to "también en la lista de todas las apps|apps del inicio|orden del inicio|dock|todas las apps|ver la lista de fondos en vivo|grilla",
        R.drawable.l_compass to "norte arriba",
        R.drawable.l_rotate_cw to "giro",
        R.drawable.l_layers to "inclinación",
        R.drawable.l_sliders to "tamaño|tamaño de las apps|tamaño de los botones|zoom|altura|lugar",
        R.drawable.l_pin to "mostrar lugares y misiones|también cerca de tus lugares|cerca",
        R.drawable.l_flag to "tarjeta con la próxima misión",
        R.drawable.l_move to "mover el mapa al cambiar de pantalla|movimiento del fondo al mover el celular",
        // Cajón
        R.drawable.l_folder to "por grupos|ordenar las apps|grupo*",
        R.drawable.l_arrow_down to "a a la z",
        R.drawable.l_star to "más usadas",
    ).flatMap { (glyph, names) -> names.split('|').map { it to glyph } }.toMap()

    private val starts = map.filterKeys { it.endsWith("*") }.mapKeys { it.key.dropLast(1) }

    fun of(name: CharSequence): Int {
        val key = name.toString().trim().trimStart('¿', '¡').lowercase()
        return map[key] ?: starts.entries.firstOrNull { key.startsWith(it.key) }?.value ?: 0
    }
}

/** Un texto con su dibujo al lado, también si está centrado. El dibujo sale de [Glyphs] y cambia solo si cambia el texto. */
@SuppressLint("AppCompatCustomView", "ViewConstructor")
class IconText(context: Context) : TextView(context) {
    private var drawn: Drawable? = null
    private var base = 0
    /** El dibujo; 0 es ninguno. */
    var glyph = 0
        set(value) {
            if (field == value) return
            field = value
            drawn = if (value == 0) null else context.getDrawable(value)?.mutate()
            room()
        }

    private fun side() = (textSize * 1.3f).toInt()
    private fun gap() = (textSize * 0.45f).toInt()
    private fun room() = super.setPadding(base + if (drawn == null) 0 else side() + gap(), paddingTop, paddingRight, paddingBottom)

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) { super.setPadding(left, top, right, bottom); base = left; room() }
    override fun setTextSize(unit: Int, size: Float) { super.setTextSize(unit, size); room() }
    override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) { super.onTextChanged(text, start, before, count); if (text.isNotEmpty()) glyph = Glyphs.of(text) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val icon = drawn ?: return
        val lines = layout ?: return
        val side = side()
        val left = (0 until lines.lineCount).minOfOrNull { lines.getLineLeft(it) } ?: 0f
        val x = (totalPaddingLeft + (if (gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.LEFT) 0f else left)).toInt() - side - gap()
        val y = totalPaddingTop + (lines.height - side) / 2
        icon.setTint(currentTextColor)
        icon.setBounds(x, y, x + side, y + side)
        icon.draw(canvas)
    }
}
