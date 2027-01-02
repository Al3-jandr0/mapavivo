package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

/** La pantalla de inicio: [room] es lo que hay que dejar libre en cada borde para no tapar las apps. */
interface Home { val room: Rect }

/** Piezas visuales compartidas: botones flotantes, paneles inferiores y miniaturas. */
object Ui {
    val LIGHT get() = Skin.now.light
    val DARK get() = Skin.now.dark
    val SHEET get() = Skin.now.sheet
    val FIELD get() = Skin.now.sheetField
    val MUTED get() = Skin.now.muted
    val PINK get() = Skin.now.button

    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

    /** Fondo redondeado que responde al toque. */
    fun pressable(color: Int, radius: Float): RippleDrawable = object : RippleDrawable(
        ColorStateList.valueOf(Color.argb(60, 128, 128, 128)), rounded(color, radius), null,
    ) {
        // Todo lo que se toca pasa por acá: es el único lugar donde poner el sonido de los botones.
        private var down = false
        override fun onStateChange(states: IntArray): Boolean {
            val now = android.R.attr.state_pressed in states
            if (now && !down) Sfx.play(Cue.TAP)
            down = now
            return super.onStateChange(states)
        }
    }

    fun roundButton(context: Context, icon: Int, label: String, action: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        contentDescription = label
        tooltipText = label
        Skin.bind(this) {
            it.background = pressable(LIGHT, dp(it.context, 32).toFloat())
            it.setColorFilter(DARK)
        }
        elevation = dp(context, 6).toFloat()
        setOnClickListener { action() }
    }

    fun text(context: Context, value: CharSequence, sp: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(context).dress(value, sp, color, bold)

    /** Igual, con el dibujo que le toque según [Glyphs]. */
    fun iconText(context: Context, value: CharSequence, sp: Float, color: Int = Color.WHITE, bold: Boolean = false): IconText = IconText(context).dress(value, sp, color, bold)

    private fun <T : TextView> T.dress(value: CharSequence, sp: Float, color: Int, bold: Boolean): T = apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    /** Un dibujo chico delante de un campo o una llave. */
    fun lead(view: TextView, name: CharSequence, color: Int = MUTED) {
        val glyph = Glyphs.of(name).takeIf { it != 0 } ?: return
        val side = dp(view.context, 20)
        view.setCompoundDrawablesRelative(view.context.getDrawable(glyph)!!.mutate().apply { setTint(color); setBounds(0, 0, side, side) }, null, null, null)
        view.compoundDrawablePadding = dp(view.context, 12)
    }

    fun field(context: Context, label: String) = EditText(context).apply {
        hint = label
        setSingleLine()
        setTextColor(Color.WHITE)
        setHintTextColor(MUTED)
        background = rounded(FIELD, dp(context, 14).toFloat())
        val pad = dp(context, 14)
        setPadding(pad, pad, pad, pad)
        lead(this, label)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }

    /** Fila deslizable de opciones en forma de píldora; llama a [picked] con la posición elegida. */
    fun chips(context: Context, labels: List<CharSequence>, selected: Int, picked: (Int) -> Unit): View {
        val row = LinearLayout(context)
        val radius = dp(context, 20).toFloat()
        val views = mutableListOf<TextView>()
        fun paint(chosen: Int) = views.forEachIndexed { i, chip ->
            chip.isSelected = i == chosen
            chip.background = pressable(if (i == chosen) LIGHT else FIELD, radius)
            chip.setTextColor(if (i == chosen) DARK else Color.WHITE)
        }
        labels.forEachIndexed { i, label ->
            val chip = iconText(context, label, 14f).apply {
                gravity = Gravity.CENTER
                minHeight = dp(context, 44)
                setPadding(dp(context, 14), 0, dp(context, 14), 0)
                setOnClickListener { paint(i); picked(i) }
            }
            views += chip
            row.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(context, 8) })
        }
        paint(selected)
        return HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    /** Deslizador con su nombre arriba. */
    fun slider(context: Context, label: String, from: Float, to: Float, value: Float, change: (Float) -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(iconText(context, label, 14f, MUTED))
        addView(SeekBar(context).skin().apply {
            contentDescription = label
            max = 200
            progress = ((value - from) / (to - from) * max).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, at: Int, byUser: Boolean) { if (byUser) change(from + (to - from) * at / max) }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }, LinearLayout.LayoutParams(MATCH, dp(context, 40)))
    }

    class Action(val icon: Int, val label: String, val description: String = label, val color: Int = Color.WHITE, val run: () -> Unit)

    /** Acciones en una sola fila: dibujo arriba y nombre corto abajo. */
    fun actions(context: Context, list: List<Action>) = LinearLayout(context).apply {
        list.forEachIndexed { i, action ->
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = pressable(FIELD, dp(context, 16).toFloat())
                setPadding(0, dp(context, 11), 0, dp(context, 9))
                contentDescription = action.description
                isFocusable = true
                addView(ImageView(context).apply { setImageResource(action.icon); setColorFilter(action.color) },
                    LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)))
                addView(text(context, action.label, 12f, action.color).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(context, 5), 0, 0) })
                setOnClickListener { action.run() }
            }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (i > 0) marginStart = dp(context, 8) })
        }
    }

    /** Botón ancho con texto. */
    fun wideButton(context: Context, label: String, color: Int, textColor: Int, action: () -> Unit) =
        iconText(context, label, 15f, textColor, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(context, 50)
            background = pressable(color, dp(context, 25).toFloat())
            isFocusable = true
            setOnClickListener { action() }
        }

    /** Un [wideButton] que sigue a la paleta aunque cambie con él a la vista: el principal y el común. */
    fun main(view: TextView) { Skin.bind(view) { it.background = pressable(PINK, dp(it.context, 25).toFloat()); it.setTextColor(DARK) } }
    fun quiet(view: TextView) { Skin.bind(view) { it.background = pressable(FIELD, dp(it.context, 25).toFloat()) } }

    /**
     * Panel que sube desde abajo. Con [dim] en false, el mapa se sigue viendo sin oscurecer
     * (sirve para elegir el estilo y ver el cambio en el momento). [head] reemplaza al título. Con [beside], en la pantalla
     * de inicio queda al lado de las apps, que se pueden seguir tocando; en las demás no cambia nada.
     */
    fun sheet(activity: Activity, title: String, maxHeight: Float, dim: Boolean, head: View? = null, beside: Boolean = false, fill: (Dialog, LinearLayout) -> Unit): Dialog {
        val room = if (beside) (activity as? Home)?.room else null
        val pad = dp(activity, if (room == null) 20 else 16)
        val dialog = object : Dialog(activity) {
            // Lo que se toca afuera responde igual: una app se abre, otro negocio muestra su ficha.
            override fun onTouchEvent(event: MotionEvent) = if (event.action == MotionEvent.ACTION_OUTSIDE) { dismiss(); true } else super.onTouchEvent(event)
        }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, 0, pad, pad)
        }
        fill(dialog, content)
        val limit = (activity.resources.displayMetrics.heightPixels * maxHeight).toInt()
        val scroll = object : ScrollView(activity) {
            override fun onMeasure(w: Int, h: Int) =
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) limit else minOf(limit, MeasureSpec.getSize(h)), MeasureSpec.AT_MOST))
        }.apply { addView(content) }
        val radius = dp(activity, 26).toFloat()
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            Skin.bind(this) {
                it.background = GradientDrawable().apply {
                    setColor(SHEET)
                    if (room == null) cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f) else cornerRadius = radius
                }
            }
            addView(Skin.bind(View(activity)) { it.background = rounded(Skin.now.edge, radius) },
                LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(activity, 10)
                })
            addView((head ?: iconText(activity, title, 20f, bold = true)).apply { setPadding(pad, dp(activity, 12), pad, dp(activity, 12)) })
            addView(scroll, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        // El panel llega hasta el borde de abajo y deja libre la barra de navegación. A una ventana como esta Android no le
        // avisa cuánto ocupa la barra, así que se mide: con el teclado abierto el panel queda más arriba y no hace falta nada.
        if (room == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = activity.windowManager.currentWindowMetrics
            val free = metrics.bounds.bottom - metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
            root.setPadding(0, 0, 0, metrics.bounds.bottom - free)
            val at = IntArray(2)
            // Antes de dibujar la ventana ya está en su lugar; durante el acomodo, todavía no.
            root.viewTreeObserver.addOnPreDrawListener {
                root.getLocationOnScreen(at)
                val under = (at[1] + root.height - free).coerceAtLeast(0)
                if (under != root.paddingBottom) root.setPadding(0, 0, 0, under)
                true
            }
            // Si el teclado de atrás se va, Android baja el panel sin volver a dibujarlo: se mide de nuevo cuando ya llegó.
            for (wait in longArrayOf(250, 500, 900)) root.postDelayed({ root.invalidate() }, wait)
        }
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            decorView.setPadding(0, 0, 0, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setDecorFitsSystemWindows(false)
                // Si no, el panel queda arriba de la barra de navegación y por debajo se asoma la pantalla. El teclado sí lo empuja.
                attributes = attributes.apply { fitInsetsTypes = WindowInsets.Type.ime() }
            }
            // Sin la sombra que Android a veces pone detrás de los botones: abajo ya hay panel liso.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced = false
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH, WRAP)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (room != null) {
                val bar = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom else 0
                setGravity(Gravity.BOTTOM or Gravity.LEFT)
                setLayout(activity.window.decorView.width - room.left - room.right, WRAP)
                attributes = attributes.apply { x = room.left; y = bar + room.bottom }
                addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
            }
            if (dim) setDimAmount(0.45f) else clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        activity.currentFocus?.let { activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
        dialog.show()
        Sfx.play(Cue.OPEN)
        return dialog
    }
}

/** Miniatura de un mundo: un pedacito de mapa inventado con sus colores. */
class WorldThumb(context: Context, world: World) : View(context) {
    private val look = Look.of(context, world)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    var chosen = false
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val box = RectF(2 * d, 2 * d, w - 2 * d, h - 2 * d)
        canvas.save()
        path.reset()
        path.addRoundRect(box, 14 * d, 14 * d, Path.Direction.CW)
        canvas.clipPath(path)
        canvas.drawColor(look.color(Tint.GROUND))
        paint.style = Paint.Style.FILL
        paint.color = look.color(Tint.WATER)
        path.reset()
        path.moveTo(0f, 0f); path.lineTo(w * 0.7f, 0f)
        path.quadTo(w * 0.42f, h * 0.22f, 0f, h * 0.42f); path.close()
        canvas.drawPath(path, paint)
        paint.color = look.color(Tint.PARK)
        canvas.drawRect(w * 0.62f, h * 0.62f, w * 0.86f, h * 0.86f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * d
        paint.color = look.color(Tint.ROAD)
        for (i in 0..3) {
            val o = w * (0.1f + i * 0.28f)
            canvas.drawLine(o, h, o + w * 0.55f, h * 0.3f, paint)
            canvas.drawLine(0f, h * (0.35f + i * 0.24f), w, h * (0.55f + i * 0.24f), paint)
        }
        paint.strokeWidth = 4 * d
        paint.color = look.color(Tint.MAJOR)
        canvas.drawLine(0f, h * 0.8f, w, h * 0.32f, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(w * 0.5f, h * 0.56f, 6 * d, paint)
        paint.color = look.color(Tint.ME)
        canvas.drawCircle(w * 0.5f, h * 0.56f, 4 * d, paint)
        canvas.restore()
        if (chosen) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3 * d
            paint.color = Color.WHITE
            canvas.drawRoundRect(box, 14 * d, 14 * d, paint)
        }
    }
}
