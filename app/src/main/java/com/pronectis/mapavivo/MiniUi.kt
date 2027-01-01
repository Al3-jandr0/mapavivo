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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate

/** Aspecto de las miniapps, tomado de los bocetos: azul liso, rectángulos sin redondear y títulos en Barlow Condensed. */
object MiniUi {
    val NAVY = 0xFF1B1E3C.toInt()
    val FIELD = 0xFF2B2F55.toInt()
    val PINK = 0xFFF76CA5.toInt()
    val SOFT_PINK = 0xFFFF9CC4.toInt()
    val SUB = 0xFFB4BBDC.toInt()
    val ORANGE = 0xFFFFB13D.toInt()
    val LILAC = 0xFF6F7BC0.toInt()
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

    fun label(context: Context, value: String, color: Int = SOFT_PINK) = title(context, value.uppercase(), 16f, color).apply { letterSpacing = 0.05f }

    fun button(context: Context, value: String, main: Boolean, action: () -> Unit) = Ui.text(context, value, 16f, if (main) NAVY else Color.WHITE, bold = true).apply {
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
        addView(Ui.text(context, name, 13f, SUB))
    }

    /** Lo que se ganó al terminar, o [why] si no alcanzó. */
    fun pay(context: Context, gain: Gain?, why: String) = Ui.text(context,
        if (gain == null) why else "${Player.news(context, gain)}. ${Player(context).title(gain.stat)}: ${Player(context).levels().getValue(gain.stat).shown}",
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
    fun item(context: Context, glyph: Int, name: String, detail: String, main: Boolean = false, action: () -> Unit) = row(context).apply {
        background = Ui.pressable(FIELD, 0f)
        setPadding(Ui.dp(context, 12), Ui.dp(context, 11), Ui.dp(context, 14), Ui.dp(context, 11))
        addView(square(context, glyph, 40, if (main) PINK else NAVY, if (main) NAVY else Color.WHITE), LinearLayout.LayoutParams(Ui.dp(context, 40), Ui.dp(context, 40)))
        addView(column(context).apply {
            addView(Ui.text(context, name, 16f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            addView(Ui.text(context, detail, 13f, SUB))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = Ui.dp(context, 12) })
        setOnClickListener { action() }
    }

    /** La semana, con una marca en los días entrenados y borde en hoy. */
    fun week(context: Context, days: List<Boolean>) = LinearLayout(context).apply {
        val today = LocalDate.now().dayOfWeek.value - 1
        listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom").forEachIndexed { i, name ->
            addView(column(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(if (days[i]) square(context, R.drawable.l_check, 36) else View(context).apply { setBackgroundColor(FIELD) },
                    LinearLayout.LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36)))
                addView(Ui.text(context, name, 13f, if (i == today) Color.WHITE else SUB, bold = i == today).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 5), 0, 0) })
                contentDescription = name + if (days[i]) ": entrenaste" else ""
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
    }

    /** Solapas de una pantalla. */
    fun tabs(context: Context, names: List<String>, selected: Int, picked: (Int) -> Unit) = LinearLayout(context).apply {
        names.forEachIndexed { i, name ->
            val on = i == selected
            addView(Ui.text(context, name, 14f, if (on) NAVY else Color.WHITE, bold = on).apply {
                gravity = Gravity.CENTER
                background = Ui.pressable(if (on) PINK else FIELD, 0f)
                isSelected = on
                isFocusable = true
                setOnClickListener { if (!on) picked(i) }
            }, LinearLayout.LayoutParams(0, Ui.dp(context, 44), 1f))
        }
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

/** Cambia el texto solo si es otro: así un contador no redibuja ni avisa de más. */
fun TextView.show(value: String) { if (text.toString() != value) text = value }
