package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch

/** El ícono de una app, con la marca de que tiene avisos. */
class NoticeIcon(context: Context) : ImageView(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private var count = 0
    private var mark = NoticeMark.NADA

    fun notices(count: Int, mark: NoticeMark) {
        if (this.count == count && this.mark == mark) return
        this.count = count
        this.mark = mark
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (count == 0 || mark == NoticeMark.NADA) return
        val d = resources.displayMetrics.density
        val side = minOf(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom) / 2f
        val r = (if (mark == NoticeMark.NUMERO) 9f else 6.5f) * d
        // En la esquina del dibujo, sin salirse de la vista.
        val x = ((paddingLeft + width - paddingRight) / 2f + side * 0.74f).coerceAtMost(width - r - 2 * d)
        val y = ((paddingTop + height - paddingBottom) / 2f - side * 0.74f).coerceAtLeast(r + 2 * d)
        // El borde la separa de un ícono de su mismo color.
        paint.color = Skin.now.base
        canvas.drawCircle(x, y, r + 2 * d, paint)
        paint.color = Skin.now.accent
        canvas.drawCircle(x, y, r, paint)
        if (mark != NoticeMark.NUMERO) return
        paint.color = Skin.now.base
        paint.textSize = (if (count > 9) 10f else 12f) * d
        canvas.drawText(if (count > 9) "9+" else "$count", x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }
}

/** La canción que suena: tapa, nombre y controles, con una línea de cuánto va. */
class MusicBar(context: Context, private val open: () -> Unit) : LinearLayout(context) {
    private val paint = Paint()
    private val art = ImageView(context)
    private val title = Ui.text(context, "", 14f, bold = true)
    private val artist = Ui.text(context, "", 12f)
    private val back = button(R.drawable.l_skip_back, "Canción anterior") { Notices.back() }
    private val play = button(R.drawable.l_pause, "Pausar la música") { Notices.toggle() }
    private val next = button(R.drawable.l_skip_forward, "Canción siguiente") { Notices.next() }
    private var song: Song? = null

    private fun dp(value: Int) = Ui.dp(context, value)

    private fun button(icon: Int, label: String, run: () -> Unit) = ImageView(context).apply {
        setImageResource(icon)
        contentDescription = label
        isFocusable = true
        val pad = Ui.dp(context, 9)
        setPadding(pad, pad, pad, pad)
        setOnClickListener { run() }
    }

    init {
        gravity = android.view.Gravity.CENTER_VERTICAL
        setWillNotDraw(false)
        setPadding(dp(8), 0, dp(2), 0)
        art.scaleType = ImageView.ScaleType.CENTER_CROP
        art.clipToOutline = true
        art.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, dp(6).toFloat()) }
        addView(art, LayoutParams(dp(40), dp(40)))
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            listOf(title, artist).forEach { it.maxLines = 1; it.ellipsize = TextUtils.TruncateAt.END; addView(it) }
        }, LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10); marginEnd = dp(4) })
        listOf(back, play, next).forEach { addView(it, LayoutParams(dp(38), dp(44))) }
        setOnClickListener { open() }
        Skin.bind(this) { it.paintSkin() }
    }

    private fun paintSkin() {
        background = Ui.pressable(Skin.fade(Skin.now.pin, 235), 0f)
        artist.setTextColor(Skin.now.sub)
        listOf(back, play, next).forEach { it.background = Ui.pressable(Color.TRANSPARENT, dp(22).toFloat()); it.setColorFilter(Color.WHITE) }
        play.setColorFilter(Skin.now.accent)
        show(song)
    }

    fun show(next: Song?) {
        song = next ?: return
        title.show(next.title.ifEmpty { "Sin título" })
        artist.show(next.artist)
        artist.visibility = if (next.artist.isEmpty()) GONE else VISIBLE
        contentDescription = listOf(next.title, next.artist).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Música" }
        if (next.art != null) { art.colorFilter = null; art.setImageBitmap(next.art); art.setBackgroundColor(Color.TRANSPARENT); art.setPadding(0, 0, 0, 0) }
        else { art.setImageResource(R.drawable.l_music); art.setColorFilter(Skin.now.accent); art.setBackgroundColor(Skin.now.field); dp(9).let { art.setPadding(it, it, it, it) } }
        play.setImageResource(if (next.playing) R.drawable.l_pause else R.drawable.l_play)
        play.contentDescription = if (next.playing) "Pausar la música" else "Seguir la música"
        back.visibility = if (next.back) VISIBLE else GONE
        this.next.visibility = if (next.next) VISIBLE else GONE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = song ?: return
        val part = now.progress(SystemClock.elapsedRealtime()) ?: return
        val line = dp(2).toFloat()
        paint.color = Skin.now.track
        canvas.drawRect(0f, height - line, width.toFloat(), height.toFloat(), paint)
        paint.color = Skin.now.accent
        canvas.drawRect(0f, height - line, width * part, height.toFloat(), paint)
        // Con la pantalla apagada u otra app adelante Android no dibuja, así que tampoco se vuelve a pedir.
        if (now.playing) postInvalidateDelayed(1000)
    }
}

/** Permiso, puntitos y música. */
object NoticeSheet {
    fun show(activity: Activity): Dialog {
        val prefs = Prefs(activity)
        fun gap(top: Int) = MiniUi.below(activity, top)
        fun open(vararg intents: Intent) = intents.any { try { activity.startActivity(it); true } catch (_: Exception) { false } }
        val content = MiniUi.column(activity)
        var tried = false
        var drawn: Boolean? = null

        fun paint(force: Boolean = false) {
            val allowed = Notices.allowed(activity)
            if (drawn == allowed && !force) return
            drawn = allowed
            content.removeAllViews()
            fun say(text: String, sp: Float = 15f) = content.addView(Ui.text(activity, text, sp, Ui.MUTED), gap(if (sp < 13f) 16 else 6))
            fun button(label: String, main: Boolean, run: () -> Unit) = content.addView(Ui.wideButton(activity, label, if (main) Ui.PINK else Ui.FIELD, if (main) Ui.DARK else Color.WHITE, run), gap(if (main) 16 else 10))
            if (!allowed) {
                say("Una marca en las apps que tienen avisos, y la canción que suena con sus controles sobre el mapa.")
                say("Android pide un permiso para eso. Mapa Vivo solo cuenta los avisos: no guarda ni manda lo que dicen.")
                button(if (tried) "Probar de nuevo" else "Dar el permiso", true) { tried = true; open(*Notices.askIntents(activity).toTypedArray()) }
                if (tried && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    content.addView(Ui.iconText(activity, "Si Android no te deja", 16f, bold = true), gap(22))
                    say("Frena a las apps que no vienen de Play Store, con un cartel de ajuste restringido o acceso denegado. Cerralo, abrí la información de la app, tocá los tres puntos de arriba y elegí Permitir ajustes restringidos. Después probá de nuevo.", 14f)
                    button("Abrir la información de la app", false) { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))) }
                }
                return
            }
            content.addView(Ui.iconText(activity, "Apps con avisos", 14f, Ui.MUTED))
            content.addView(Ui.chips(activity, NoticeMark.entries.map { it.title }, prefs.noticeMark.ordinal) { prefs.noticeMark = NoticeMark.entries[it] }, gap(8))
            content.addView(Switch(activity).skin().apply {
                text = "Música en el inicio"
                Ui.lead(this, text)
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = Ui.dp(activity, 54)
                isChecked = prefs.musicBar
                setOnCheckedChangeListener { _, on -> prefs.musicBar = on }
            }, gap(10))
            say("La barra aparece cuando suena algo y se va a los 10 minutos de pausarla.", 14f)
            button("Sacar el permiso", false) { open(*Notices.askIntents(activity).toTypedArray()) }
            say("Mapa Vivo solo cuenta los avisos: no guarda ni manda lo que dicen.", 12f)
        }

        val dialog = Ui.sheet(activity, "Avisos y música", 0.66f, dim = false) { _, box -> box.addView(content); paint() }
        // Al volver de la pantalla de Android, el permiso puede haber cambiado.
        // Se espera a que termine la transición: si el panel cambia de alto en el medio, puede quedar a la vista el dibujo viejo.
        dialog.window?.decorView?.let { decor ->
            val again = Runnable { paint(force = tried) }
            decor.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
                decor.removeCallbacks(again)
                if (focused) { Notices.wake(activity); decor.postDelayed(again, 400); decor.postDelayed({ decor.requestLayout(); decor.invalidate() }, 1100) }
            }
        }
        return dialog
    }
}
