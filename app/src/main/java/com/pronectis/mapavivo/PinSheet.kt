package com.pronectis.mapavivo

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.widget.LinearLayout
import android.widget.Toast

/** Lo que se abre al tocar una marca propia del mapa: la ficha de un lugar importante o la de una misión. */
object PinSheet {
    /** [changed] corre cada vez que algo del mapa pudo cambiar. */
    fun show(activity: Activity, pin: Pin, changed: () -> Unit) {
        val mission = if (pin.priority > 0) MissionStore.open(activity).firstOrNull { it.id == pin.id } else null
        val place = PlaceStore.all(activity).firstOrNull { it.id == (if (pin.priority > 0) mission?.placeId else pin.id) }
        if (place != null) place(activity, place, changed) else if (mission != null) mission(activity, mission, pin, changed) else changed()
    }

    private fun toast(activity: Activity, text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

    /** Edita o crea una misión; si hay que marcar su punto, abre el mapa. */
    private fun after(activity: Activity, changed: () -> Unit): (Long?) -> Unit = { spot ->
        if (spot != null) activity.startActivity(Intent(activity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SPOT, spot))
        changed()
    }

    private fun place(activity: Activity, place: Place, changed: () -> Unit) {
        val head = ShopSheet.head(activity, Icons(activity).mine(place.kind.glyph, place.kind.color, 46f), place.name, place.kind.title.takeIf { it != place.name }, place.lat to place.lon)
        Ui.sheet(activity, place.name, 0.62f, dim = false, beside = true, head = head) { dialog, box ->
            fun act(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
            box.addView(Ui.actions(activity, listOf(
                act(R.drawable.l_navigation, "Ir", "Cómo llegar") { ShopSheet.route(activity, place.lat, place.lon) },
                act(R.drawable.l_flag, "Misión", "Nueva misión acá") { MissionSheet.at(activity, "", null, place, after(activity, changed)) },
                act(R.drawable.l_pencil, "Editar", "Editar lugar") { PlaceSheet.show(activity, place.lat, place.lon, old = place) { changed(); toast(activity, "Guardado: ${it.name}") } },
                act(R.drawable.l_trash, "Borrar", "Borrar lugar") {
                    AlertDialog.Builder(activity).setTitle("¿Borrar \"${place.name}\"?").setMessage("Las misiones que tenga quedan marcadas en el mismo punto.")
                        .setPositiveButton("Borrar") { _, _ -> PlaceStore.drop(activity, place); changed() }.setNegativeButton("Cancelar", null).show()
                },
            )))
            ContactStore.at(activity, place)?.let { contact ->
                box.addView(Ui.actions(activity, ContactsActivity.talk(activity, contact) { dialog.dismiss() } + act(R.drawable.l_users, "Contacto", "Abrir contacto") { ContactsActivity.open(activity, contact) }),
                    LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 8) })
            }
            val list = MiniUi.column(activity)
            box.addView(list, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 6) })
            fun paint() {
                list.removeAllViews()
                val missions = MissionStore.sorted(MissionStore.open(activity).filter { it.placeId == place.id }, emptyList(), null)
                if (missions.isEmpty()) list.addView(Ui.text(activity, "Sin misiones acá.", 14f, Ui.MUTED), MiniUi.below(activity, 10))
                missions.forEach { mission ->
                    list.addView(MiniUi.row(activity).apply {
                        background = Ui.pressable(Ui.FIELD, Ui.dp(activity, 16).toFloat())
                        addView(MiniUi.icon(activity, R.drawable.l_circle_check, "Cumplir ${mission.title}", Ui.PINK) { complete(activity, mission); changed(); paint() }.apply { background = null })
                        addView(MiniUi.column(activity).apply {
                            addView(Ui.text(activity, mission.title, 15f).apply { maxLines = 2 })
                            addView(Ui.text(activity, listOfNotNull(mission.due?.let { Mission.dateLabel(it) }, Mission.hearts(mission.priority)).joinToString(" · "), 13f, Ui.MUTED))
                        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                        setPadding(0, Ui.dp(activity, 6), Ui.dp(activity, 12), Ui.dp(activity, 6))
                        isFocusable = true
                        setOnClickListener { dialog.dismiss(); MissionSheet.show(activity, mission, saved = after(activity, changed)) }
                    }, MiniUi.below(activity, 8))
                }
            }
            paint()
        }
    }

    private fun mission(activity: Activity, mission: Mission, pin: Pin, changed: () -> Unit) {
        val type = listOfNotNull(mission.due?.let { Mission.dateLabel(it) }, Mission.hearts(mission.priority)).joinToString(" · ")
        val head = ShopSheet.head(activity, Icons(activity).mine(pin.glyph, pin.color, 46f), mission.title, type, pin.lat to pin.lon)
        Ui.sheet(activity, mission.title, 0.5f, dim = false, beside = true, head = head) { dialog, box ->
            fun act(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
            box.addView(Ui.actions(activity, listOf(
                act(R.drawable.l_circle_check, "Cumplir", "Cumplir misión") { complete(activity, mission); changed() },
                act(R.drawable.l_navigation, "Ir", "Cómo llegar") { ShopSheet.route(activity, pin.lat, pin.lon) },
                act(R.drawable.l_pencil, "Editar", "Editar misión") { MissionSheet.show(activity, mission, saved = after(activity, changed)) },
            )))
        }
    }

    private fun complete(activity: Activity, mission: Mission) = toast(activity, "¡Misión cumplida! " + Campaign.complete(activity, mission))
}
