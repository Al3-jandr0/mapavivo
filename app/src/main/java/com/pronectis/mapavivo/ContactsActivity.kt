package com.pronectis.mapavivo

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.concurrent.thread

/** Miniapp de contactos: quién es cada uno, cómo hablarle y dónde vive. */
class ContactsActivity : Activity() {
    private lateinit var search: EditText
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = MiniUi.column(this).apply { setBackgroundColor(MiniUi.NAVY) }
        root.addView(MiniUi.title(this, "CONTACTOS", 40f), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { marginStart = dp(20); topMargin = dp(16) })
        search = Ui.field(this, "Buscar contacto").apply {
            background = Ui.rounded(MiniUi.FIELD, 0f)
            addTextChangedListener(Typed { paint() })
        }
        root.addView(search, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(dp(20), dp(14), dp(20), 0) })
        list = MiniUi.column(this)
        empty = Ui.text(this, "", 15f, MiniUi.SUB).apply { setPadding(0, dp(18), 0, 0) }
        root.addView(ScrollView(this).apply {
            addView(MiniUi.column(context).apply {
                setPadding(dp(20), 0, dp(20), dp(16))
                addView(empty)
                addView(list)
            })
        }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        root.addView(LinearLayout(this).apply {
            setPadding(dp(20), dp(10), dp(20), dp(12))
            addView(MiniUi.button(context, "Nuevo contacto", main = true) { edit(null) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.button(context, "De la agenda", main = false) { pick() }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        })
        keyboardEdges(root) { top, bottom -> root.setPadding(0, top, 0, bottom) }
        setContentView(root)
        if (savedInstanceState == null) openAsked()
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); openAsked() }

    /** El que se pidió desde el mapa. */
    private fun openAsked() {
        val id = intent.getLongExtra(ID, 0)
        intent.removeExtra(ID)
        ContactStore.find(this, id)?.let(::card)
    }

    override fun onResume() { super.onResume(); paint() }

    private fun paint() {
        val all = ContactStore.all(this)
        val shown = Contact.sorted(all.filter { it.matches(App.plain(search.text.toString())) })
        val places = PlaceStore.all(this).associateBy { it.id }
        val here = Prefs(this).lastFix()
        search.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        empty.text = if (all.isEmpty()) "Sumá a tu gente y marcá dónde vive cada uno: su casa aparece en el mapa." else "No hay nadie con ese nombre."
        list.removeAllViews()
        shown.forEach { contact ->
            val home = contact.placeId?.let(places::get)
            list.addView(MiniUi.row(this).apply {
                background = Ui.pressable(MiniUi.FIELD, 0f)
                setPadding(dp(12), dp(11), dp(6), dp(11))
                contentDescription = contact.name
                isFocusable = true
                addView(avatar(contact, 44), LinearLayout.LayoutParams(dp(44), dp(44)))
                addView(MiniUi.column(context).apply {
                    addView(Ui.text(context, contact.name, 16f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                    addView(Ui.text(context, contact.bond.title + " · " + (home?.let { far(here, it) } ?: "Sin casa marcada"), 13f, MiniUi.SUB))
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
                if (home != null) addView(MiniUi.icon(context, R.drawable.l_pin, "Ver la casa de ${contact.name}", MiniUi.PINK) { seeHome(this@ContactsActivity, home) }.apply { background = null })
                if (contact.phone.isNotEmpty()) addView(MiniUi.icon(context, R.drawable.l_phone, "Llamar a ${contact.name}") { call(this@ContactsActivity, contact.phone) }.apply { background = null })
                setOnClickListener { card(contact) }
            }, MiniUi.below(this, 10))
        }
    }

    private fun far(here: Pair<Double, Double>?, home: Place): String {
        if (here == null) return "Casa marcada"
        val out = FloatArray(1)
        Location.distanceBetween(here.first, here.second, home.lat, home.lon, out)
        return if (out[0] < 1000) "a ${(out[0] / 10).toInt() * 10} m" else "a %.1f km".format(Locale("es"), out[0] / 1000)
    }

    private fun avatar(contact: Contact, side: Int) = MiniUi.title(this, contact.initials, side * 0.5f, MiniUi.NAVY).apply {
        gravity = Gravity.CENTER
        setBackgroundColor(contact.bond.place.color)
    }

    // --- Un contacto ---

    private fun card(contact: Contact) {
        val home = ContactStore.home(this, contact)
        val head = MiniUi.row(this).apply {
            addView(avatar(contact, 52), LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(MiniUi.column(context).apply {
                addView(Ui.text(context, contact.name, 20f, bold = true))
                addView(Ui.text(context, listOf(contact.bond.title, contact.phone).filter { it.isNotEmpty() }.joinToString(" · "), 14f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(14) })
        }
        Ui.sheet(this, contact.name, 0.7f, dim = true, head = head) { dialog, box ->
            fun act(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }
            box.addView(Ui.actions(this, talk(this, contact) { dialog.dismiss() } + listOfNotNull(
                home?.let { act(R.drawable.l_navigation, "Ir", "Cómo llegar") { ShopSheet.route(this, it.lat, it.lon) } },
                act(R.drawable.l_pencil, "Editar", "Editar contacto") { edit(contact) },
            )))
            if (contact.note.isNotEmpty()) box.addView(Ui.text(this, contact.note, 15f), MiniUi.below(this, 16))
            if (home == null) box.addView(Ui.wideButton(this, "Marcar su casa", Ui.PINK, Ui.DARK) { dialog.dismiss(); house(contact) }, MiniUi.below(this, 16))
            else {
                box.addView(Ui.wideButton(this, "Ver en el mapa", Ui.PINK, Ui.DARK) { dialog.dismiss(); seeHome(this, home) }, MiniUi.below(this, 16))
                box.addView(Ui.wideButton(this, "Cambiar la casa", Ui.FIELD, android.graphics.Color.WHITE) { dialog.dismiss(); house(contact) }, MiniUi.below(this, 10))
            }
        }
    }

    /** Crear o editar. [start]: lo que vino de la agenda. */
    private fun edit(old: Contact?, start: Contact? = null) {
        val from = old ?: start
        var bond = from?.bond ?: Bond.AMIGO
        Ui.sheet(this, if (old == null) "Nuevo contacto" else "Editar contacto", 0.8f, dim = true) { dialog, box ->
            val name = Ui.field(this, "Nombre").apply { setText(from?.name.orEmpty()); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS }
            val phone = Ui.field(this, "Teléfono").apply { setText(from?.phone.orEmpty()); inputType = InputType.TYPE_CLASS_PHONE }
            val note = Ui.field(this, "Nota (piso, timbre, lo que quieras)").apply { setText(from?.note.orEmpty()) }
            box.addView(name, MiniUi.below(this, 0))
            box.addView(phone, MiniUi.below(this, 10))
            box.addView(Ui.chips(this, Bond.entries.map { Icons.label(this, it.place, it.title) }, bond.ordinal) { bond = Bond.entries[it] }, MiniUi.below(this, 14))
            box.addView(note, MiniUi.below(this, 14))
            box.addView(Ui.wideButton(this, "Guardar", Ui.PINK, Ui.DARK) {
                val title = name.text.toString().trim().take(Contact.NAME)
                if (title.isEmpty()) { toast("Ponele un nombre."); return@wideButton }
                val fresh = (from ?: Contact(System.currentTimeMillis(), "")).copy(name = title, phone = phone.text.toString().trim().take(30), bond = bond, note = note.text.toString().trim().take(300))
                ContactStore.save(this, fresh)
                dialog.dismiss()
                paint()
                if (old == null) house(fresh)
            }, MiniUi.below(this, 18))
            if (old != null) box.addView(Ui.wideButton(this, "Borrar contacto", Ui.FIELD, android.graphics.Color.WHITE) { dialog.dismiss(); delete(old) }, MiniUi.below(this, 10))
        }
    }

    private fun delete(contact: Contact) {
        val mine = ContactStore.home(this, contact)?.let { ContactStore.owns(contact, it) } == true
        AlertDialog.Builder(this).setTitle("¿Borrar a ${contact.name}?")
            .setMessage(if (mine) "También se borra su casa del mapa. En la agenda del teléfono no cambia nada." else "En la agenda del teléfono no cambia nada.")
            .setPositiveButton("Borrar") { _, _ -> ContactStore.delete(this, contact); paint() }.setNegativeButton("Cancelar", null).show()
    }

    /** Dónde vive: por dirección, con la mira en el mapa o con un lugar que ya estaba guardado. */
    private fun house(contact: Contact) = Ui.sheet(this, "Casa de ${contact.name}", 0.8f, dim = true) { dialog, box ->
        fun set(lat: Double, lon: Double) {
            if (!ContactStore.settle(this, contact, lat, lon)) { toast("Llegaste al máximo de lugares."); return }
            dialog.dismiss()
            paint()
            toast("Casa marcada en el mapa")
        }
        val home = ContactStore.home(this, contact)
        val results = MiniUi.column(this)
        fun say(text: String) { results.removeAllViews(); results.addView(Ui.text(this, text, 14f, Ui.MUTED), MiniUi.below(this, 10)) }
        fun option(glyph: Int, name: String, detail: String, run: () -> Unit) = results.addView(MiniUi.item(this, glyph, name, detail, action = run).apply { background = Ui.pressable(Ui.FIELD, dp(14).toFloat()) }, MiniUi.below(this, 8))
        val address = Ui.field(this, "Dirección (calle, número, ciudad)").apply { imeOptions = EditorInfo.IME_ACTION_SEARCH }
        fun look() {
            val query = address.text.toString().trim()
            if (query.isEmpty()) return
            if (!Geocoder.isPresent()) { say("Este teléfono no tiene buscador de direcciones."); return }
            say("Buscando…")
            thread {
                @Suppress("DEPRECATION")
                val found = try { Geocoder(this, Locale.getDefault()).getFromLocationName(query, 5) } catch (_: java.io.IOException) { null } catch (_: IllegalArgumentException) { null }
                runOnUiThread {
                    if (isDestroyed || !dialog.isShowing) return@runOnUiThread
                    if (found.isNullOrEmpty()) { say(if (found == null) "No se pudo buscar. Fijate si tenés internet." else "No encontré esa dirección. Probá con la ciudad, o marcala en el mapa."); return@runOnUiThread }
                    results.removeAllViews()
                    found.forEach { spot -> val line = spot.getAddressLine(0) ?: query; option(R.drawable.l_pin, line.substringBefore(','), line.substringAfter(',', "").trim()) { set(spot.latitude, spot.longitude) } }
                }
            }
        }
        address.setOnEditorActionListener { _, _, _ -> look(); true }
        box.addView(address, MiniUi.below(this, 0))
        box.addView(Ui.wideButton(this, "Buscar", Ui.PINK, Ui.DARK) { look() }, MiniUi.below(this, 10))
        box.addView(Ui.wideButton(this, "Marcar en el mapa", Ui.FIELD, android.graphics.Color.WHITE) {
            dialog.dismiss()
            startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SPOT, contact.id))
        }, MiniUi.below(this, 10))
        box.addView(results)
        val taken = ContactStore.all(this).mapNotNull { it.placeId }.toSet()
        val free = PlaceStore.all(this).filter { it.id !in taken && it.kind in setOf(PlaceKind.AMIGOS, PlaceKind.FAMILIA, PlaceKind.CASA, PlaceKind.INTERES) }
        if (free.isNotEmpty()) {
            box.addView(Ui.text(this, "O usá un lugar que ya guardaste", 13f, Ui.MUTED), MiniUi.below(this, 16))
            box.addView(Ui.chips(this, free.map { Icons.label(this, it) }, -1) { ContactStore.save(this, contact.copy(placeId = free[it].id)); dialog.dismiss(); paint() }, MiniUi.below(this, 8))
        }
        if (home != null) box.addView(Ui.wideButton(this, "Quitar la casa", Ui.FIELD, android.graphics.Color.WHITE) {
            if (ContactStore.owns(contact, home)) PlaceStore.drop(this, home)
            ContactStore.save(this, contact.copy(placeId = null))
            dialog.dismiss()
            paint()
        }, MiniUi.below(this, 16))
    }

    // --- Agenda del teléfono ---

    /** La agenda la muestra el teléfono y entrega solo el que se elige: no hace falta el permiso de contactos. */
    private fun pick() = try {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), PICK)
    } catch (_: android.content.ActivityNotFoundException) { toast("Este teléfono no tiene una agenda para elegir.") }

    @Deprecated("La versión nueva exige AndroidX.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PICK || resultCode != RESULT_OK || uri == null) return
        val found = try {
            contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { if (it.moveToFirst()) it.getString(0).orEmpty() to it.getString(1).orEmpty() else null }
        } catch (_: RuntimeException) { null }
        if (found == null) { toast("No se pudo leer ese contacto."); return }
        val same = ContactStore.all(this).firstOrNull { App.plain(it.name) == App.plain(found.first) && Contact.digits(it.phone) == Contact.digits(found.second) }
        if (same != null) { toast("${same.name} ya está."); card(same) } else edit(null, Contact(System.currentTimeMillis(), found.first, found.second))
    }

    companion object {
        private const val PICK = 1
        private const val ID = "contacto"

        fun open(context: Context, contact: Contact) = context.startActivity(MiniApp.CONTACTOS.intent(context).putExtra(ID, contact.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))

        fun seeHome(activity: Activity, home: Place) = activity.startActivity(Intent(activity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PIN, "l${home.id}"))

        /** Llamar y escribirle, si tiene teléfono. */
        fun talk(activity: Activity, contact: Contact, before: () -> Unit): List<Ui.Action> = if (contact.phone.isEmpty()) emptyList() else listOf(
            Ui.Action(R.drawable.l_phone, "Llamar", "Llamar a ${contact.name}") { before(); call(activity, contact.phone) },
            Ui.Action(R.drawable.l_chat, "WhatsApp", "WhatsApp a ${contact.name}") { before(); write(activity, contact.phone) },
        )

        /** Abre el marcador con el número puesto: nunca llama solo. */
        fun call(activity: Activity, phone: String) = open(activity, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)), "No hay una app para llamar.")

        private fun write(activity: Activity, phone: String) {
            // Con el código de país alcanza el enlace; sin él, WhatsApp lo busca en la agenda.
            val intents = if (phone.trim().startsWith("+")) listOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + Contact.digits(phone))))
                else listOf("com.whatsapp", "com.whatsapp.w4b").map { Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", phone, null)).setPackage(it) }
            if (intents.none { try { activity.startActivity(it); true } catch (_: Exception) { false } }) Toast.makeText(activity, "No se pudo abrir WhatsApp.", Toast.LENGTH_SHORT).show()
        }

        private fun open(activity: Activity, intent: Intent, sorry: String) { try { activity.startActivity(intent) } catch (_: Exception) { Toast.makeText(activity, sorry, Toast.LENGTH_SHORT).show() } }
    }
}
