package com.pronectis.mapavivo

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Deja lugar para las barras del teléfono y para el teclado. */
private fun Activity.keyboardEdges(view: View, use: (Int, Int) -> Unit) {
    MiniUi.edges(this, view) { _, _ -> }
    view.setOnApplyWindowInsetsListener { _, insets ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            use(bars.top, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            use(insets.systemWindowInsetTop, insets.systemWindowInsetBottom)
        }
        insets
    }
}

private open class Typed(val changed: (String) -> Unit) : TextWatcher {
    override fun afterTextChanged(text: Editable) = changed(text.toString())
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
}

/** Miniapp de notas: todas a la vista, en dos columnas. */
class NotesActivity : Activity() {
    private lateinit var search: EditText
    private lateinit var left: LinearLayout
    private lateinit var right: LinearLayout
    private lateinit var empty: TextView

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = MiniUi.column(this).apply { setBackgroundColor(MiniUi.NAVY) }
        root.addView(MiniUi.title(this, "NOTAS", 40f), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { marginStart = dp(20); topMargin = dp(16) })
        search = Ui.field(this, "Buscar nota").apply {
            background = Ui.rounded(MiniUi.FIELD, 0f)
            addTextChangedListener(Typed { paint() })
        }
        root.addView(search, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(dp(20), dp(14), dp(20), 0) })
        left = MiniUi.column(this)
        right = MiniUi.column(this)
        empty = Ui.text(this, "", 15f, MiniUi.SUB).apply { setPadding(0, dp(18), 0, 0) }
        root.addView(ScrollView(this).apply {
            addView(MiniUi.column(context).apply {
                setPadding(dp(20), 0, dp(20), dp(16))
                addView(empty)
                addView(LinearLayout(context).apply {
                    addView(this@NotesActivity.left, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                    addView(this@NotesActivity.right, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
                })
            })
        }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        root.addView(LinearLayout(this).apply {
            setPadding(dp(20), dp(10), dp(20), dp(12))
            addView(MiniUi.button(context, "Nueva nota", main = true) { NoteActivity.start(this@NotesActivity) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.button(context, "Nueva lista", main = false) { NoteActivity.start(this@NotesActivity, list = true) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        })
        keyboardEdges(root) { top, bottom -> root.setPadding(0, top, 0, bottom) }
        setContentView(root)
    }

    override fun onResume() { super.onResume(); paint() }

    private fun paint() {
        val all = NoteStore.all(this)
        val query = App.plain(search.text.toString())
        val shown = Note.sorted(all.filter { it.matches(query) })
        search.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        empty.text = if (all.isEmpty()) "Anotá lo que no querés olvidar: una idea, las compras, una dirección." else "Ninguna nota dice eso."
        left.removeAllViews()
        right.removeAllViews()
        // Cada una va a la columna que viene más corta.
        val tall = intArrayOf(0, 0)
        shown.forEach { note ->
            val at = if (tall[0] <= tall[1]) 0 else 1
            tall[at] += 3 + if (note.title.isBlank()) 0 else 1 + note.title.length / 18
            tall[at] += note.items?.size?.coerceAtMost(LINES) ?: note.text.lines().sumOf { 1 + it.length / 22 }.coerceAtMost(LINES)
            (if (at == 0) left else right).addView(card(note), MiniUi.below(this, 10))
        }
    }

    private fun text(note: Note) = Ui.text(this, note.text.trim(), 14f, MiniUi.SUB).apply { maxLines = LINES; ellipsize = TextUtils.TruncateAt.END }

    private fun card(note: Note) = MiniUi.column(this).apply {
        val color = note.tone?.color(Skin.world)
        background = Ui.pressable(MiniUi.FIELD, 0f).let { base ->
            if (color == null) base else LayerDrawable(arrayOf(Ui.rounded(color, 0f), base)).apply { setLayerInset(1, 0, dp(5), 0, 0) }
        }
        setPadding(dp(12), dp(if (color == null) 11 else 15), dp(12), dp(12))
        contentDescription = note.headline()
        if (note.title.isNotBlank() || note.pinned) addView(MiniUi.row(context).apply {
            gravity = Gravity.TOP
            addView(if (note.title.isBlank()) text(note) else Ui.text(context, note.title, 16f, bold = true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            if (note.pinned) addView(ImageView(context).apply { setImageResource(R.drawable.l_thumbtack); setColorFilter(MiniUi.PINK) }, LinearLayout.LayoutParams(dp(16), dp(16)))
        })
        if (note.text.isNotBlank() && (note.title.isNotBlank() || !note.pinned)) addView(text(note).apply { if (note.title.isNotBlank()) setPadding(0, dp(4), 0, 0) })
        note.items?.filter { it.text.isNotBlank() }?.let { items ->
            items.sortedBy { it.done }.take(LINES).forEach { item ->
                addView(MiniUi.row(context).apply {
                    addView(ImageView(context).apply { setImageResource(if (item.done) R.drawable.l_circle_check else R.drawable.l_circle); setColorFilter(if (item.done) MiniUi.PINK else MiniUi.SUB) }, LinearLayout.LayoutParams(dp(15), dp(15)))
                    addView(Ui.text(context, item.text, 14f, if (item.done) MiniUi.LILAC else Color.WHITE).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; if (item.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG },
                        LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(8) })
                }, MiniUi.below(context, 5))
            }
            if (items.size > LINES) addView(Ui.text(context, "y ${items.size - LINES} más", 12f, MiniUi.SUB), MiniUi.below(context, 5))
        }
        setOnClickListener { NoteActivity.start(this@NotesActivity, note.id) }
    }

    private companion object { const val LINES = 7 }
}

/** Una nota abierta. Se guarda sola al salir. */
class NoteActivity : Activity() {
    private lateinit var note: Note
    private lateinit var body: LinearLayout
    private lateinit var tools: LinearLayout
    private var gone = false
    private val rows = mutableListOf<EditText>()

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun change(next: Note) { note = next.copy(changed = System.currentTimeMillis()) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Al girar o volver, una nota nueva ya tiene su número.
        val id = savedInstanceState?.getLong(ID) ?: intent.getLongExtra(ID, 0).takeIf { it != 0L } ?: System.currentTimeMillis()
        note = NoteStore.find(this, id) ?: Note(id, items = if (intent.getBooleanExtra(LIST, false)) listOf(NoteItem("")) else null)
        val root = MiniUi.column(this).apply { setBackgroundColor(MiniUi.NAVY) }
        tools = MiniUi.row(this).apply { setPadding(dp(10), dp(6), dp(10), 0) }
        root.addView(tools)
        root.addView(ScrollView(this).apply {
            isFillViewport = true
            body = MiniUi.column(context).apply { setPadding(dp(20), dp(6), dp(20), dp(20)) }
            addView(body)
        }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        keyboardEdges(root) { top, bottom -> root.setPadding(0, top, 0, bottom) }
        setContentView(root)
        paint()
        if (note.isEmpty) (rows.firstOrNull() ?: body.getChildAt(1)).let { field -> field.postDelayed({ focus(field) }, 350) }
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putLong(ID, note.id) }

    override fun onPause() {
        super.onPause()
        if (!gone && (note.changed != 0L)) NoteStore.save(this, note)
    }

    private fun focus(view: View) {
        view.requestFocus()
        getSystemService(InputMethodManager::class.java).showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun paint() {
        paintTools()
        body.removeAllViews()
        rows.clear()
        body.addView(field("Título", note.title, 26f) { change(note.copy(title = it)) }.apply { typeface = MiniUi.face(context); setSingleLine(); imeOptions = EditorInfo.IME_ACTION_NEXT })
        val items = note.items
        if (items == null) {
            body.addView(field("Escribí acá", note.text, 17f) { change(note.copy(text = it)) }.apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
                gravity = Gravity.TOP
                setLineSpacing(0f, 1.15f)
            }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
            return
        }
        items.forEachIndexed { i, item -> body.addView(row(i, item)) }
        body.addView(MiniUi.button(this, "Agregar renglón", main = false) { insert(note.items.orEmpty().size) }, MiniUi.below(this, 12))
    }

    private fun paintTools() {
        tools.removeAllViews()
        fun tool(glyph: Int, name: String, on: Boolean = false, run: () -> Unit) = tools.addView(MiniUi.icon(this, glyph, name, if (on) MiniUi.PINK else MiniUi.SUB, run))
        tool(R.drawable.l_left, "Volver") { finish() }
        tools.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        tool(R.drawable.l_thumbtack, if (note.pinned) "Soltar" else "Fijar arriba", note.pinned) { change(note.copy(pinned = !note.pinned)); paintTools() }
        tool(if (note.items == null) R.drawable.l_list_checks else R.drawable.l_type, if (note.items == null) "Pasar a lista" else "Pasar a texto") {
            change(if (note.items == null) note.asList().let { if (it.items!!.isEmpty()) it.copy(items = listOf(NoteItem(""))) else it } else note.asText())
            paint()
        }
        tool(R.drawable.l_palette, "Color", note.tone != null) { colors() }
        tool(R.drawable.l_flag, "Crear misión") {
            if (note.isEmpty) toast("Escribí algo primero.")
            else MissionSheet.at(this, note.headline(), null) { spot ->
                toast("Misión creada")
                if (spot != null) startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SPOT, spot))
            }
        }
        tool(R.drawable.l_share_2, "Compartir") {
            if (note.isEmpty) toast("Escribí algo primero.")
            else startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, note.share()), null))
        }
        tool(R.drawable.l_trash, "Borrar nota") { delete() }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun delete() {
        fun go() { gone = true; NoteStore.delete(this, note.id); finish() }
        if (note.isEmpty) { go(); return }
        AlertDialog.Builder(this).setTitle("¿Borrar esta nota?").setMessage("No se puede recuperar.")
            .setPositiveButton("Borrar") { _, _ -> go() }.setNegativeButton("Cancelar", null).show()
    }

    private fun colors() = Ui.sheet(this, "Color", 0.4f, dim = true) { dialog, box ->
        box.addView(IconSheet.tones(this, "Color de la nota", note.tone, IntArray(1)) { change(note.copy(tone = it)); paintTools(); dialog.dismiss() })
    }

    private fun field(label: String, value: String, sp: Float, typed: (String) -> Unit) = EditText(this).apply {
        hint = label
        setText(value)
        textSize = sp
        setTextColor(Color.WHITE)
        setHintTextColor(MiniUi.LILAC)
        background = null
        setPadding(0, dp(8), 0, dp(8))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        // Girar la pantalla no tiene que devolver texto viejo: manda la nota.
        isSaveEnabled = false
        addTextChangedListener(Typed(typed))
    }

    private fun edit(at: Int, item: (NoteItem) -> NoteItem) = change(note.copy(items = note.items.orEmpty().mapIndexed { i, it -> if (i == at) item(it) else it }))

    private fun insert(at: Int) {
        change(note.copy(items = note.items.orEmpty().toMutableList().apply { add(at, NoteItem("")) }))
        paint()
        focus(rows[at])
    }

    private fun remove(at: Int) {
        change(note.copy(items = note.items.orEmpty().filterIndexed { i, _ -> i != at }))
        paint()
        rows.getOrNull((at - 1).coerceAtLeast(0))?.let { it.requestFocus(); it.setSelection(it.text.length) }
    }

    private fun row(at: Int, item: NoteItem): View = MiniUi.row(this).apply {
        addView(MiniUi.icon(context, if (item.done) R.drawable.l_circle_check else R.drawable.l_circle, if (item.done) "Destildar" else "Tildar", if (item.done) MiniUi.PINK else MiniUi.SUB) { edit(at) { it.copy(done = !it.done) }; paint() })
        addView(field("", item.text, 17f) { text -> edit(at) { it.copy(text = text) } }.apply {
            rows += this
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_NEXT
            if (item.done) { paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG; setTextColor(MiniUi.LILAC) }
            // Con un teclado de verdad se espera a que suelten la tecla: si no, el renglón nuevo la recibe y pasa de largo.
            // Enter sigue en un renglón nuevo; borrar en uno vacío lo saca.
            setOnEditorActionListener { _, _, event -> if (event == null || event.action == KeyEvent.ACTION_UP) insert(at + 1); true }
            setOnKeyListener { _, code, event -> (code == KeyEvent.KEYCODE_DEL && event.action == KeyEvent.ACTION_DOWN && text.isEmpty() && note.items.orEmpty().size > 1).also { if (it) remove(at) } }
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        addView(MiniUi.icon(context, R.drawable.l_x, "Sacar renglón", MiniUi.LILAC) { remove(at) })
    }

    companion object {
        private const val ID = "nota"
        private const val LIST = "lista"
        fun start(context: Context, id: Long = 0, list: Boolean = false) =
            context.startActivity(Intent(context, NoteActivity::class.java).putExtra(ID, id).putExtra(LIST, list))
    }
}
