package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Aspecto de las miniapps, tomado de los bocetos: fondo liso, rectángulos sin redondear y títulos en Barlow Condensed. Los colores son los de la paleta ([Skin]); los nombres, los de la primera. */
object MiniUi {
    val NAVY get() = Skin.now.base
    val FIELD get() = Skin.now.field
    val PINK get() = Skin.now.accent
    val SOFT_PINK get() = Skin.now.soft
    val SUB get() = Skin.now.sub
    val ORANGE get() = Skin.now.second
    val LILAC get() = Skin.now.dim
    private var face: Typeface? = null

    fun face(context: Context): Typeface = face ?: (try { Typeface.createFromAsset(context.assets, "fonts/BarlowCondensed-Bold.ttf") }
        catch (_: RuntimeException) { Typeface.DEFAULT_BOLD }).also { face = it }

    fun title(context: Context, value: CharSequence, sp: Float, color: Int = Color.WHITE) = TextView(context).apply {
        text = value
        typeface = face(context)
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
    }

    /** Título de una sección, con su dibujo. */
    fun label(context: Context, value: String, color: Int = SOFT_PINK) = IconText(context).apply {
        typeface = face(context)
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTextColor(color)
        letterSpacing = 0.05f
        text = value.uppercase()
    }

    fun button(context: Context, value: String, main: Boolean, action: () -> Unit) = Ui.iconText(context, value, 16f, if (main) NAVY else Color.WHITE, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = Ui.dp(context, 56)
        setPadding(Ui.dp(context, 10), 0, Ui.dp(context, 10), 0)
        background = Ui.pressable(if (main) PINK else FIELD, 0f)
        isFocusable = true
        setOnClickListener { action() }
    }

    /** Un dato grande con su nombre abajo. */
    fun stat(context: Context, value: String, name: String, sp: Float = 36f): LinearLayout = column(context).apply {
        addView(title(context, value, sp))
        addView(Ui.iconText(context, name, 13f, SUB))
    }

    /** Lo que se ganó al terminar, o [why] si no alcanzó. */
    fun pay(context: Context, gain: Gain?, why: String) = Ui.text(context,
        if (gain == null) why else "${Player.news(context, gain)}. ${Player(context).title(gain.stat)}: nivel ${Player(context).levels().getValue(gain.stat).number}",
        15f, if (gain == null) SUB else ORANGE, bold = gain != null)

    fun column(context: Context) = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun row(context: Context) = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }

    fun square(context: Context, glyph: Int, sizeDp: Int, back: Int = PINK, front: Int = NAVY) = ImageView(context).apply {
        setBackgroundColor(back)
        setImageResource(glyph)
        setColorFilter(front)
        val pad = Ui.dp(context, sizeDp) / 5
        setPadding(pad, pad, pad, pad)
    }

    /** Renglón tocable: cuadrado con dibujo, título y detalle. */
    fun item(context: Context, glyph: Int, name: CharSequence, detail: String, main: Boolean = false, action: () -> Unit) = row(context).apply {
        background = Ui.pressable(FIELD, 0f)
        setPadding(Ui.dp(context, 12), Ui.dp(context, 11), Ui.dp(context, 14), Ui.dp(context, 11))
        addView(square(context, glyph, 40, if (main) PINK else NAVY, if (main) NAVY else Color.WHITE), LinearLayout.LayoutParams(Ui.dp(context, 40), Ui.dp(context, 40)))
        addView(column(context).apply {
            addView(Ui.text(context, name, 16f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            addView(Ui.text(context, detail, 13f, SUB))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = Ui.dp(context, 12) })
        setOnClickListener { action() }
    }

    /** Dibujo tocable sin fondo. */
    fun icon(context: Context, glyph: Int, name: String, color: Int = SUB, action: () -> Unit) = ImageView(context).apply {
        setImageResource(glyph)
        setColorFilter(color)
        val pad = Ui.dp(context, 11)
        setPadding(pad, pad, pad, pad)
        background = Ui.pressable(NAVY, 0f)
        contentDescription = name
        tooltipText = name
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 46), Ui.dp(context, 46))
        setOnClickListener { action() }
    }

    fun below(context: Context, top: Int, height: Int = Ui.WRAP) = LinearLayout.LayoutParams(Ui.MATCH, height).apply { topMargin = Ui.dp(context, top) }

    /** Pantalla hasta los bordes, con los íconos del teléfono en claro. */
    @Suppress("DEPRECATION")
    fun edges(activity: Activity, view: View, use: (Int, Int) -> Unit) {
        activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        view.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                use(bars.top, bars.bottom)
            } else use(insets.systemWindowInsetTop, insets.systemWindowInsetBottom)
            insets
        }
    }
}

/** Una pantalla con solapas abajo, cada una con su dibujo y su nombre. Lo que va adentro se pone en [box]. */
class TabScreen(private val activity: Activity, private val tabs: List<Pair<String, Int>>, private val picked: (Int) -> Unit) {
    val box = MiniUi.column(activity)
    private val scroll = ScrollView(activity).apply { isFillViewport = true; clipToPadding = false; addView(box) }
    /** Lo que queda libre abajo de todo. */
    private var low = 0
    private val nav = LinearLayout(activity).apply { setBackgroundColor(DEEP) }
    private val plus = MiniUi.square(activity, R.drawable.l_plus, 60).apply {
        background = Ui.pressable(MiniUi.PINK, 0f)
        elevation = Ui.dp(activity, 6).toFloat()
        isFocusable = true
        visibility = View.GONE
    }

    init {
        fun dp(value: Int) = Ui.dp(activity, value)
        val root = MiniUi.column(activity).apply {
            setBackgroundColor(MiniUi.NAVY)
            addView(FrameLayout(context).apply {
                addView(scroll, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                addView(plus, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.END or Gravity.BOTTOM).apply { marginEnd = dp(18); bottomMargin = dp(18) })
            }, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
            addView(nav)
        }
        MiniUi.edges(activity, root) { top, bottom ->
            box.setPadding(dp(20), dp(16) + top, dp(20), low)
            nav.setPadding(dp(6), dp(8), dp(6), dp(8) + bottom)
        }
        activity.setContentView(root)
    }

    /** Marca la solapa [at] y deja [box] vacío. [add] es lo que hace el botón +, si en esta solapa hay algo para agregar. */
    fun start(at: Int, addName: String = "", add: (() -> Unit)? = null) {
        box.removeAllViews()
        plus.visibility = if (add == null) View.GONE else View.VISIBLE
        plus.contentDescription = addName
        plus.setOnClickListener { add?.invoke() }
        // Que el botón no tape el último renglón.
        low = Ui.dp(activity, if (add == null) 24 else 96)
        box.setPadding(box.paddingLeft, box.paddingTop, box.paddingRight, low)
        nav.removeAllViews()
        tabs.forEachIndexed { i, (name, glyph) ->
            val on = i == at
            nav.addView(MiniUi.column(activity).apply {
                gravity = Gravity.CENTER
                background = Ui.pressable(DEEP, 0f)
                isSelected = on
                isFocusable = true
                addView(ImageView(context).apply {
                    setImageResource(glyph)
                    setColorFilter(if (on) MiniUi.NAVY else MiniUi.SUB)
                    setBackgroundColor(if (on) MiniUi.PINK else DEEP)
                    setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 4))
                }, LinearLayout.LayoutParams(Ui.dp(context, 58), Ui.dp(context, 32)))
                addView(Ui.text(context, name, 13f, if (on) Color.WHITE else MiniUi.SUB, bold = on).apply { maxLines = 1; gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 4), 0, 0) })
                setOnClickListener { if (!on) { scroll.scrollTo(0, 0); picked(i) } }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
    }

    private companion object { val DEEP get() = Skin.now.deep }
}

/** Cambia el texto solo si es otro: así un contador no redibuja ni avisa de más. */
fun TextView.show(value: String) { if (text.toString() != value) text = value }
