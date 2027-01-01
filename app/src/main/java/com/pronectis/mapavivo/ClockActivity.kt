package com.pronectis.mapavivo

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale

/** Miniapp de reloj: alarmas, cronómetro y temporizador. */
class ClockActivity : Activity() {
    private lateinit var box: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var tab = ALARMS
    /** Lo que cambia solo con el paso del tiempo en la pestaña abierta. */
    private var refresh: () -> Unit = { }
    private var picked: ((String) -> Unit)? = null

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt(TAB) ?: intent.getIntExtra(TAB, ALARMS)
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(MiniUi.NAVY); isFillViewport = true; addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(16) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tab = intent.getIntExtra(TAB, tab)
    }

    override fun onSaveInstanceState(state: Bundle) { super.onSaveInstanceState(state); state.putInt(TAB, tab) }

    override fun onStart() {
        super.onStart()
        visible = true
        Clocks.sync(this)
        // Si algo está sonando y la pantalla de apagado no se ve, se llega desde acá.
        if (RingService.ringing.isNotEmpty()) startActivity(Intent(this, RingActivity::class.java))
        handler.post(tick)
    }

    override fun onResume() { super.onResume(); paint() }

    override fun onStop() {
        visible = false
        handler.removeCallbacks(tick)
        Clocks.notes(this)
        super.onStop()
    }

    private val tick = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, if (tab == WATCH) 40 else 250) }
    }

    private fun paint() {
        refresh = { }
        box.removeAllViews()
        box.addView(MiniUi.title(this, "RELOJ", 40f))
        box.addView(LinearLayout(this).apply {
            listOf("Alarmas", "Cronómetro", "Temporizador").forEachIndexed { i, name ->
                addView(Ui.text(context, name, 14f, if (i == tab) MiniUi.NAVY else Color.WHITE, bold = true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    background = Ui.pressable(if (i == tab) MiniUi.PINK else MiniUi.FIELD, 0f)
                    isSelected = i == tab
                    setOnClickListener { if (tab != i) { tab = i; paint() } }
                }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { if (i > 0) marginStart = dp(6) })
            }
        }, MiniUi.below(this, 14))
        when (tab) { WATCH -> paintWatch(); TIMERS -> paintTimers(); else -> paintAlarms() }
        // Un cronómetro que se apaga a mitad de camino no sirve.
        if (tab == WATCH && Clocks.watch(this).on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        refresh()
    }

    // --- Alarmas ---

    private fun paintAlarms() {
        val alarms = Clocks.alarms(this)
        val next = MiniUi.label(this, "")
        box.addView(next, MiniUi.below(this, 24))
        var shown = alarms.map { it.on to it.snoozed }
        refresh = {
            val now = Clocks.alarms(this)
            // Sonó o se pospuso mientras la lista estaba abierta.
            if (now.map { it.on to it.snoozed } != shown) { shown = now.map { it.on to it.snoozed }; handler.post(::paint) }
            val at = now.mapNotNull { it.upcoming() }.minOrNull()
            next.show((if (at == null) "Ninguna alarma prendida" else "Suena en ${Say.until(at - System.currentTimeMillis())}").uppercase())
        }
        if (alarms.any { it.on }) problems().forEach { (title, detail, fix) -> box.addView(MiniUi.item(this, R.drawable.g_alert, title, detail, main = true, action = fix), MiniUi.below(this, 10)) }
        alarms.forEach { box.addView(alarmRow(it), MiniUi.below(this, 10)) }
        box.addView(MiniUi.button(this, "Nueva alarma", main = alarms.isEmpty()) { edit(null) }, MiniUi.below(this, 14))
        box.addView(Ui.text(this, "Abrir el reloj del teléfono", 14f, MiniUi.SUB).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setOnClickListener { if (!ClockPainter.openAlarms(context)) toast("No encontré otra app de alarmas.") }
        }, MiniUi.below(this, 8))
    }

    private fun alarmRow(alarm: Alarm) = MiniUi.row(this).apply {
        background = Ui.pressable(MiniUi.FIELD, 0f)
        setPadding(dp(16), dp(10), dp(12), dp(10))
        val hour = Say.hour(context, alarm.hour, alarm.minute)
        val dim = if (alarm.on || alarm.snoozed > 0) Color.WHITE else MiniUi.LILAC
        addView(MiniUi.column(context).apply {
            addView(MiniUi.title(context, hour, 42f, dim))
            val detail = if (alarm.snoozed > 0) "Pospuesta hasta las ${Say.hour(context, alarm.snoozed)}" else alarm.repeat()
            addView(Ui.text(context, listOf(alarm.name, detail).filter { it.isNotEmpty() }.joinToString(" · "), 14f, if (alarm.on) MiniUi.SUB else MiniUi.LILAC))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        addView(Switch(context).apply {
            isChecked = alarm.on || alarm.snoozed > 0
            contentDescription = "Alarma de las $hour"
            minWidth = dp(56)
            minHeight = dp(48)
            setOnCheckedChangeListener { _, on ->
                Clocks.put(context, if (on) alarm.armed() else alarm.copy(on = false, snoozed = 0))
                if (on) { said(alarm.armed()); askNotes() }
                paint()
            }
        })
        setOnClickListener { edit(alarm) }
    }

    private fun said(alarm: Alarm) { alarm.next(ZonedDateTime.now())?.let { toast("Suena en ${Say.until(it.toInstant().toEpochMilli() - System.currentTimeMillis())}") } }

    /** Lo que impediría que una alarma suene o se vea, con cómo arreglarlo. */
    private fun problems(): List<Triple<String, String, () -> Unit>> {
        val manager = getSystemService(NotificationManager::class.java)
        fun screen(action: String, app: Boolean = true) = { try { startActivity(Intent(action).apply { if (app) data = Uri.parse("package:$packageName") }) } catch (_: Exception) { toast("No pude abrir ese ajuste.") } }
        return listOfNotNull(
            if (!Clocks.canPlan(this)) Triple("Las alarmas no van a sonar", "Falta permitir alarmas y recordatorios. Tocá para permitir.", screen(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) else null,
            if (!manager.areNotificationsEnabled()) Triple("No se va a ver cuando suene", "Faltan las notificaciones. Tocá para permitir.", ::allowNotes) else null,
            if (Build.VERSION.SDK_INT >= 34 && !manager.canUseFullScreenIntent()) Triple("No se ve con el teléfono bloqueado", "Falta permitir la pantalla completa. Tocá para permitir.",
                screen(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)) else null,
            if (getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) <= getSystemService(AudioManager::class.java).run { if (Build.VERSION.SDK_INT >= 28) getStreamMinVolume(AudioManager.STREAM_ALARM) else 0 })
                Triple("El volumen de alarmas está al mínimo", "Tocá para subirlo.") { getSystemService(AudioManager::class.java).adjustStreamVolume(AudioManager.STREAM_ALARM, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); paint() } else null,
        )
    }

    private fun needsNotes() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** La primera vez se pide sola; después queda el aviso en la lista. */
    private fun askNotes() {
        val sp = Clocks.sp(this)
        if (!needsNotes() || sp.getBoolean(ASKED, false)) return
        sp.edit().putBoolean(ASKED, true).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTES)
    }

    private fun allowNotes() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && needsNotes() && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTES)
        else try { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } catch (_: Exception) { toast("No pude abrir ese ajuste.") }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTES) paint()
    }

    private fun edit(old: Alarm?): Dialog {
        var now = old ?: LocalTime.now().let { Alarm(0, if (it.hour >= 22) 7 else (it.hour + 1) % 24, 0) }
        fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }
        val dialog = Ui.sheet(this, if (old == null) "Nueva alarma" else "Editar alarma", 0.9f, dim = true) { dialog, sheet ->
            val half = !DateFormat.is24HourFormat(this)
            val wheels = Wheels(this)
            val hours = if (half) wheels.add("Hora", (1..12).map { "$it" }, (now.hour + 11) % 12) else wheels.add("Hora", (0..23).map { two(it) }, now.hour)
            wheels.colon()
            val minutes = wheels.add("Minutos", (0..59).map { two(it) }, now.minute)
            val noon = if (half) wheels.add("Mañana o tarde", listOf("a. m.", "p. m."), if (now.hour >= 12) 1 else 0) else null
            sheet.addView(wheels.view)
            sheet.addView(LinearLayout(this).apply {
                Alarm.DAYS.forEachIndexed { i, name ->
                    addView(Ui.text(context, name, 13f, bold = true).apply {
                        gravity = Gravity.CENTER
                        fun show() {
                            val chosen = now.days shr i and 1 == 1
                            background = Ui.pressable(if (chosen) Ui.PINK else Ui.FIELD, dp(14).toFloat())
                            setTextColor(if (chosen) Ui.DARK else Color.WHITE)
                            isSelected = chosen
                        }
                        show()
                        setOnClickListener { now = now.copy(days = now.days xor (1 shl i)); show() }
                    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (i > 0) marginStart = dp(5) })
                }
            }, gap(14))
            sheet.addView(Ui.text(this, "Sin días elegidos, suena una sola vez.", 13f, Ui.MUTED), gap(6))
            val name = Ui.field(this, "Nombre (opcional)").apply { setText(now.name) }
            sheet.addView(name, gap(12))

            sheet.addView(Ui.text(this, "Tono", 13f, Ui.MUTED, bold = true), gap(14))
            val sounds = FrameLayout(this)
            fun paintSounds() {
                sounds.removeAllViews()
                val other = now.sound.isNotEmpty() && now.sound != Alarm.OWN
                val title = when { !other -> "Elegir otro"; now.sound == Alarm.SILENT -> "Sin sonido"; else -> soundName(now.sound) }
                sounds.addView(Ui.chips(this, listOf("Del teléfono", "Mapa Vivo", title), if (other) 2 else if (now.sound == Alarm.OWN) 1 else 0) {
                    when (it) {
                        0 -> { now = now.copy(sound = ""); paintSounds() }
                        1 -> { now = now.copy(sound = Alarm.OWN); paintSounds() }
                        else -> pickSound(now.sound) { chosen -> now = now.copy(sound = chosen); paintSounds() }
                    }
                })
            }
            paintSounds()
            sheet.addView(sounds, gap(8))
            sheet.addView(Ui.text(this, "Posponer", 13f, Ui.MUTED, bold = true), gap(14))
            val rests = (listOf(5, 10, 15, 20) + now.snooze).distinct().sorted()
            sheet.addView(Ui.chips(this, rests.map { "$it min" }, rests.indexOf(now.snooze)) { now = now.copy(snooze = rests[it]) }, gap(8))
            sheet.addView(Switch(this).apply {
                text = "Vibrar"
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = dp(50)
                isChecked = now.vibrate
                setOnCheckedChangeListener { _, on -> now = now.copy(vibrate = on) }
            }, gap(6))
            sheet.addView(Ui.wideButton(this, "Guardar", Ui.PINK, Ui.DARK) {
                wheels.settle()
                val hour = if (noon == null) hours.value else (hours.value + 1) % 12 + 12 * noon.value
                val done = now.copy(id = if (now.id == 0) Clocks.newId(this) else now.id, hour = hour, minute = minutes.value, name = name.text.toString().trim().take(40)).armed()
                Clocks.put(this, done)
                dialog.dismiss()
                said(done)
                askNotes()
                paint()
            }, gap(12))
            if (old != null) sheet.addView(Ui.wideButton(this, "Borrar alarma", Ui.SHEET, Ui.PINK) { Clocks.remove(this, old.id); dialog.dismiss(); paint() }, gap(4))
        }
        // El teclado solo aparece si se toca el nombre o un número.
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        return dialog
    }

    private fun soundName(uri: String): String = try { RingtoneManager.getRingtone(this, Uri.parse(uri))?.getTitle(this) } catch (_: Exception) { null } ?: "Otro tono"

    private fun pickSound(now: String, done: (String) -> Unit) {
        picked = done
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Tono de la alarma").putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
        if (now.startsWith("content:")) intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(now))
        try { @Suppress("DEPRECATION") startActivityForResult(intent, REQ_SOUND) } catch (_: Exception) { toast("Este teléfono no tiene una lista de tonos.") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQ_SOUND || resultCode != RESULT_OK || data == null) return
        @Suppress("DEPRECATION") val uri = data.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        // Se prueba ahora: mejor enterarse acá que a la hora de despertarse.
        val works = uri == null || try { contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false } catch (_: Exception) { false }
        if (works) picked?.invoke(uri?.toString() ?: Alarm.SILENT) else toast("Ese tono no se puede usar desde acá. Elegí otro.")
        picked = null
    }

    // --- Cronómetro ---

    private fun paintWatch() {
        val watch = Clocks.watch(this)
        fun change(new: Watch) { Clocks.put(this, new); paint() }
        val total = MiniUi.title(this, "", 104f).apply { gravity = Gravity.CENTER; maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(40, 104, 2, android.util.TypedValue.COMPLEX_UNIT_SP) }
        val lap = MiniUi.title(this, "", 30f, MiniUi.SUB).apply { gravity = Gravity.CENTER }
        box.addView(total, MiniUi.below(this, 40, dp(120)))
        box.addView(lap, MiniUi.below(this, 2))
        refresh = {
            val now = watch.total()
            total.show(exact(now))
            lap.show(if (watch.laps.isEmpty()) "" else "Vuelta ${watch.laps.size + 1}   ${exact(now - watch.laps.last())}")
        }
        box.addView(LinearLayout(this).apply {
            val started = watch.total() > 0 || watch.on
            if (started) addView(if (watch.on) MiniUi.button(context, "Vuelta", main = false) { change(watch.copy(laps = (watch.laps + watch.total()).takeLast(MAX_LAPS))) }
                else MiniUi.button(context, "Volver a cero", main = false) { change(Watch()) }, LinearLayout.LayoutParams(0, dp(68), 1f).apply { marginEnd = dp(10) })
            addView(MiniUi.button(context, if (watch.on) "Pausar" else if (started) "Seguir" else "Empezar", main = true) { change(watch.toggle()) }, LinearLayout.LayoutParams(0, dp(68), 1f))
        }, MiniUi.below(this, 34))
        if (watch.laps.isEmpty()) return
        box.addView(MiniUi.label(this, "Vueltas"), MiniUi.below(this, 28))
        val times = watch.laps.mapIndexed { i, at -> at - (watch.laps.getOrNull(i - 1) ?: 0) }
        times.indices.reversed().forEach { i ->
            // Con tres o más ya tiene sentido marcar la mejor y la peor.
            val color = if (times.size < 3) Color.WHITE else if (times[i] == times.min()) MiniUi.ORANGE else if (times[i] == times.max()) MiniUi.LILAC else Color.WHITE
            box.addView(MiniUi.row(this).apply {
                setBackgroundColor(MiniUi.FIELD)
                setPadding(dp(16), dp(10), dp(16), dp(10))
                addView(Ui.text(context, "${i + 1}", 15f, MiniUi.SUB), LinearLayout.LayoutParams(dp(40), Ui.WRAP))
                addView(MiniUi.title(context, exact(times[i]), 26f, color), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(Ui.text(context, exact(watch.laps[i]), 15f, MiniUi.SUB))
            }, MiniUi.below(this, 6))
        }
    }

    private fun exact(ms: Long) = Fmt.time((ms / 1000).toInt()) + "," + two((ms / 10 % 100).toInt())

    // --- Temporizador ---

    private fun paintTimers() {
        val timers = Clocks.timers(this)
        val live = mutableListOf<() -> Unit>()
        timers.forEach { timer ->
            val left = MiniUi.title(this, "", 76f)
            val bar = View(this).apply { setBackgroundColor(MiniUi.ORANGE); pivotX = 0f }
            live += {
                val ms = timer.left().coerceAtLeast(0)
                left.show(Say.count(ms))
                bar.scaleX = (ms.toFloat() / timer.total.coerceAtLeast(1)).coerceIn(0f, 1f)
            }
            box.addView(MiniUi.column(this).apply {
                setBackgroundColor(MiniUi.FIELD)
                setPadding(dp(16), dp(14), dp(16), dp(16))
                addView(MiniUi.label(context, Say.span(timer.total) + if (timer.on) "" else " · en pausa"))
                addView(left, MiniUi.below(context, 4))
                addView(FrameLayout(context).apply { setBackgroundColor(MiniUi.NAVY); addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)) }, MiniUi.below(context, 10, dp(8)))
                addView(LinearLayout(context).apply {
                    fun key(label: String, main: Boolean, action: () -> Unit) = addView(MiniUi.button(context, label, main) { action(); paint() }.apply { if (!main) background = Ui.pressable(MiniUi.NAVY, 0f) },
                        LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { if (childCount > 0) marginStart = dp(8) })
                    key(if (timer.on) "Pausar" else "Seguir", true) { Clocks.put(context, if (timer.on) timer.pause() else timer.run(timer.rest)) }
                    key("+1 min", false) { Clocks.put(context, if (timer.on) timer.run(timer.left().coerceAtLeast(0) + 60_000) else timer.copy(rest = timer.rest + 60_000)) }
                    key("Quitar", false) { Clocks.removeTimer(context, timer.id) }
                }, MiniUi.below(context, 14))
            }, MiniUi.below(this, if (timer === timers.first()) 20 else 10))
        }
        val ids = timers.map { it.id to it.on }
        refresh = {
            live.forEach { it() }
            if (Clocks.timers(this).map { it.id to it.on } != ids) handler.post(::paint)
        }
        box.addView(MiniUi.label(this, if (timers.isEmpty()) "Contar hacia atrás" else "Otro temporizador"), MiniUi.below(this, 28))
        val last = Clocks.sp(this).getInt(LAST_TIMER, 300)
        val wheels = Wheels(this)
        val h = wheels.add("Horas", (0..23).map { "$it h" }, last / 3600)
        val m = wheels.add("Minutos", (0..59).map { "$it min" }, last / 60 % 60)
        val s = wheels.add("Segundos", (0..59).map { "$it s" }, last % 60)
        val quick = listOf(1, 3, 5, 10, 15, 30, 60)
        box.addView(Ui.chips(this, quick.map { if (it == 60) "1 h" else "$it min" }, -1) { h.value = quick[it] / 60; m.value = quick[it] % 60; s.value = 0 }, MiniUi.below(this, 12))
        box.addView(wheels.view, MiniUi.below(this, 10))
        box.addView(MiniUi.button(this, "Empezar", main = true) {
            wheels.settle()
            val seconds = h.value * 3600 + m.value * 60 + s.value
            if (seconds == 0) { toast("Elegí cuánto tiempo."); return@button }
            Clocks.sp(this).edit().putInt(LAST_TIMER, seconds).apply()
            Clocks.put(this, Timer(Clocks.newId(this), seconds * 1000L, false, 0, 0, 0).run(seconds * 1000L))
            askNotes()
            paint()
        }, MiniUi.below(this, 14))
        if (needsNotes()) box.addView(Ui.text(this, "Sin el permiso de notificaciones, suena igual pero no se ve al terminar.", 13f, MiniUi.SUB), MiniUi.below(this, 10))
    }

    companion object {
        const val ALARMS = 0
        const val WATCH = 1
        const val TIMERS = 2
        private const val TAB = "pestana"
        private const val ASKED = "aviso_pedido"
        private const val LAST_TIMER = "ultimo_tiempo"
        private const val REQ_NOTES = 21
        private const val REQ_SOUND = 22
        private const val MAX_LAPS = 200

        /** Si la miniapp está a la vista, sus notificaciones sobran. */
        var visible = false
            private set

        fun two(value: Int): String = "%02d".format(Locale.ROOT, value)

        fun open(context: Context, tab: Int): PendingIntent = PendingIntent.getActivity(context, 100 + tab,
            Intent(context, ClockActivity::class.java).putExtra(TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        fun start(context: Context) = context.startActivity(Intent(context, ClockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Ruedas para elegir una hora o una duración. */
class Wheels(private val activity: Activity) {
    val view = MiniUi.row(activity).apply { gravity = Gravity.CENTER }

    fun add(name: String, labels: List<String>, now: Int): NumberPicker = NumberPicker(activity).apply {
        minValue = 0
        maxValue = labels.lastIndex
        displayedValues = labels.toTypedArray()
        value = now
        wrapSelectorWheel = labels.size > 2
        // Sin teclado: los valores llevan texto ("5 min") y deslizando se llega rápido.
        descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
        contentDescription = name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) { textColor = Color.WHITE; textSize = Ui.dp(activity, 24).toFloat() }
        view.addView(this, LinearLayout.LayoutParams(0, Ui.dp(activity, 160), 1f))
    }

    fun colon() = view.addView(MiniUi.title(activity, ":", 34f).apply { gravity = Gravity.CENTER })

    /** Da por bueno lo que la rueda muestra aunque todavía esté girando. */
    fun settle() { for (i in 0 until view.childCount) view.getChildAt(i).clearFocus() }
}
