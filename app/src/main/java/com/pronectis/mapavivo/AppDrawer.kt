package com.pronectis.mapavivo

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONException
import org.json.JSONObject

/** Cómo se ordena el cajón de apps. */
enum class DrawerOrder(val title: String) { GRUPOS("Por grupos"), LETRAS("A a la Z"), USO("Más usadas") }

/** Los grupos en los que se reparten solas las apps. */
enum class AppGroup(val title: String, val glyph: Int, private vararg val kinds: AppKind) {
    REDES("Redes y chat", R.drawable.l_messages_square, AppKind.TELEFONO, AppKind.CHAT, AppKind.MENSAJES, AppKind.CORREO, AppKind.CONTACTOS, AppKind.GENTE, AppKind.REDES),
    MUSICA("Música y video", R.drawable.l_play, AppKind.MUSICA, AppKind.RADIO, AppKind.VIDEO, AppKind.PELIS, AppKind.TELE),
    JUEGOS("Juegos", R.drawable.l_gamepad_2, AppKind.JUEGOS),
    FOTOS("Fotos y diseño", R.drawable.l_cam, AppKind.CAMARA, AppKind.FOTOS, AppKind.DIBUJO),
    COMPRAS("Compras y bancos", R.drawable.l_wallet, AppKind.COMPRAS, AppKind.BANCO, AppKind.COMIDA),
    VIAJES("Mapas y viajes", R.drawable.l_map, AppKind.MAPAS, AppKind.VIAJES, AppKind.AUTO, AppKind.COLECTIVO, AppKind.CLIMA),
    SALUD("Salud y deporte", R.drawable.l_heart_pulse, AppKind.ENTRENAR, AppKind.SALUD),
    TRABAJO("Trabajo y estudio", R.drawable.l_briefcase, AppKind.CALENDARIO, AppKind.NOTAS, AppKind.NUBE, AppKind.TRABAJO, AppKind.ESTUDIO, AppKind.LIBROS, AppKind.TRADUCTOR, AppKind.ASISTENTE),
    HERRAMIENTAS("Herramientas", R.drawable.l_wrench, AppKind.WEB, AppKind.AJUSTES, AppKind.CONFIG, AppKind.RELOJ, AppKind.CALCULADORA, AppKind.ARCHIVOS, AppKind.TIENDA, AppKind.SEGURIDAD, AppKind.GRABADORA,
        AppKind.BUSCAR, AppKind.LINTERNA, AppKind.DESCARGAS, AppKind.WIDGETS, AppKind.CHIP, AppKind.HERRAMIENTAS, AppKind.MAPA_VIVO),
    OTRAS("Otras", R.drawable.l_box),
    ;

    companion object {
        /** Por el nombre interno de la app y, si no dice nada, por lo que ella misma declara ser. */
        fun of(app: App): AppGroup = AppKind.of(app)?.let { kind -> entries.firstOrNull { kind in it.kinds } } ?: when (app.category) {
            ApplicationInfo.CATEGORY_GAME -> JUEGOS
            ApplicationInfo.CATEGORY_SOCIAL -> REDES
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> MUSICA
            ApplicationInfo.CATEGORY_IMAGE -> FOTOS
            ApplicationInfo.CATEGORY_MAPS -> VIAJES
            ApplicationInfo.CATEGORY_NEWS, ApplicationInfo.CATEGORY_PRODUCTIVITY -> TRABAJO
            else -> OTRAS
        }
    }
}

/** El orden del cajón: los grupos propios, los que están cerrados y cuántas veces se abrió cada app. */
class DrawerPlan(private val prefs: Prefs) {
    private fun read(key: String) = try { JSONObject(prefs.sp.getString(key, null) ?: "{}") } catch (_: JSONException) { JSONObject() }

    /** El nombre del grupo de una app: el que se eligió o el que le toca sola. */
    fun group(app: App): String = read(Prefs.KEY_APP_GROUPS).optString(app.key).ifEmpty { AppGroup.of(app).title }

    fun move(app: App, group: String) = prefs.sp.edit().putString(Prefs.KEY_APP_GROUPS, read(Prefs.KEY_APP_GROUPS).apply {
        if (group == AppGroup.of(app).title) remove(app.key) else put(app.key, group)
    }.toString()).apply()

    fun used(app: App) = read(USES).let { prefs.sp.edit().putString(USES, it.put(app.key, it.optInt(app.key) + 1).toString()).apply() }

    fun isShut(group: String) = group in prefs.sp.getStringSet(SHUT, null).orEmpty()
    fun flip(group: String) = prefs.sp.getStringSet(SHUT, null).orEmpty().let { prefs.sp.edit().putStringSet(SHUT, if (group in it) it - group else it + group).apply() }

    /** Las apps en orden, cada tanda con el título de su grupo; sin grupos hay una sola, sin título. */
    fun sort(all: List<App>): List<Pair<String?, List<App>>> = when (prefs.drawerOrder) {
        DrawerOrder.LETRAS -> listOf(null to all)
        DrawerOrder.USO -> read(USES).let { uses -> listOf(null to all.sortedByDescending { uses.optInt(it.key) }) }
        DrawerOrder.GRUPOS -> read(Prefs.KEY_APP_GROUPS).let { moved ->
            val own = AppGroup.entries.map { it.title }
            all.groupBy { moved.optString(it.key).ifEmpty { AppGroup.of(it).title } }.toList()
                // Los grupos propios van primero, por orden alfabético.
                .sortedWith(compareBy({ own.indexOf(it.first) }, { App.plain(it.first) }))
        }
    }

    /** Elegir el orden. */
    fun sheet(activity: Activity, changed: () -> Unit) = Ui.sheet(activity, "Ordenar las apps", 0.5f, dim = true) { _, box ->
        box.addView(Ui.chips(activity, DrawerOrder.entries.map { it.title }, prefs.drawerOrder.ordinal) { prefs.drawerOrder = DrawerOrder.entries[it]; changed() })
        box.addView(Ui.text(activity, "Para pasar una app a otro grupo, mantenela apretada. Tocá el título de un grupo para cerrarlo o abrirlo.", 13f, Ui.MUTED), MiniUi.below(activity, 14))
    }

    /** Pasar una app a otro grupo, o a uno nuevo. */
    fun pick(activity: Activity, app: App, all: List<App>, changed: () -> Unit) {
        val now = group(app)
        val mine = all.map(::group).distinct().filter { name -> AppGroup.entries.none { it.title == name } }.sorted()
        Ui.sheet(activity, "Grupo de ${app.label}", 0.8f, dim = true) { dialog, box ->
            fun go(name: String) { move(app, name); dialog.dismiss(); changed() }
            val choices = mine.map { Ui.Action(R.drawable.l_folder, it, color = if (it == now) Ui.PINK else Color.WHITE) { go(it) } } +
                AppGroup.entries.map { group -> Ui.Action(group.glyph, group.title, color = if (group.title == now) Ui.PINK else Color.WHITE) { go(group.title) } }
            choices.chunked(2).forEachIndexed { i, two ->
                box.addView(Ui.actions(activity, two).apply {
                    if (two.size == 1) addView(android.view.View(activity), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = Ui.dp(activity, 8) })
                }, MiniUi.below(activity, if (i == 0) 0 else 8))
            }
            val name = Ui.field(activity, "Crear un grupo").apply { filters = arrayOf(android.text.InputFilter.LengthFilter(24)) }
            box.addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(name, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(Ui.wideButton(activity, "Crear", Ui.PINK, Ui.DARK) {
                    val text = name.text.toString().trim()
                    if (text.isEmpty()) name.error = "Ponele un nombre" else go(text)
                }, LinearLayout.LayoutParams(Ui.dp(activity, 110), Ui.WRAP).apply { marginStart = Ui.dp(activity, 8) })
            }, MiniUi.below(activity, 16))
        }
    }

    private companion object {
        const val USES = "app_uses"
        const val SHUT = "app_groups_shut"
    }
}
