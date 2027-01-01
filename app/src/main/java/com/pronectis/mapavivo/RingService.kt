package com.pronectis.mapavivo

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Algo que está sonando: una alarma o un temporizador. */
class Ring(val kind: String, val id: Int, val title: String, val detail: String, val sound: String, val vibrate: Boolean, val snooze: Int)

/** Hace sonar alarmas y temporizadores, aunque la pantalla esté apagada o el teléfono bloqueado. */
class RingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var playing: Ring? = null
    private var volume = 0f
    private var focus: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val kind = intent?.getStringExtra(KIND)
        val id = intent?.getIntExtra(ClockReceiver.ID, 0) ?: 0
        when (intent?.action) {
            RING -> if (kind != null && !has(kind, id)) read(kind, id)?.let { ringing = ringing + it }
            STOP, LATER -> ringing.firstOrNull { it.kind == kind && it.id == id }?.let { finish(it, later = intent.action == LATER) }
        }
        val now = ringing.firstOrNull()
        show(now)
        if (now == null) { stopSelf(); return START_NOT_STICKY }
        if (playing !== now) play(now)
        // Si Android cierra la app mientras suena, la vuelve a abrir con el mismo pedido.
        return START_REDELIVER_INTENT
    }

    private fun read(kind: String, id: Int): Ring? = if (kind == ClockReceiver.ALARM) Clocks.alarms(this).firstOrNull { it.id == id }?.let {
        Ring(kind, id, it.name.ifEmpty { "Alarma" }, Say.hour(this, it.hour, it.minute), it.sound, it.vibrate, it.snooze)
    } else Clocks.timers(this).firstOrNull { it.id == id }?.let { Ring(kind, id, "Temporizador", "Pasaron ${Say.span(it.total)}", Alarm.OWN, true, 1) }

    private fun show(ring: Ring?) {
        val manager = getSystemService(NotificationManager::class.java)
        // Sin sonido propio: el sonido lo pone el servicio, con el volumen de las alarmas.
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Alarmas que suenan", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        val screen = PendingIntent.getActivity(this, 1, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.l_clock).setColor(Ui.PINK).setOngoing(true).setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(screen).setContentTitle(ring?.title ?: "Reloj")
        if (ring != null) {
            note.setContentText(ring.detail).setFullScreenIntent(screen, true)
            fun act(label: String, action: String, code: Int) = note.addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.l_clock), label,
                PendingIntent.getService(this, code, order(this, action, ring), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build())
            act(later(ring), LATER, 2)
            act(stop(ring), STOP, 3)
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID, note.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED) else startForeground(ID, note.build())
        } catch (_: RuntimeException) {
            // Peor que no poder quedar en primer plano sería no avisar.
            if (ring != null) manager.notify(ID, note.build())
        }
    }

    private fun play(ring: Ring) {
        silence()
        playing = ring
        handler.postDelayed({ missed(ring) }, LIMIT_MS)
        val sounds = when (ring.sound) {
            Alarm.SILENT -> emptyList()
            Alarm.OWN -> listOf(own(this))
            else -> listOfNotNull(ring.sound.takeIf { it.isNotEmpty() }?.let(Uri::parse), RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM), own(this))
        }
        if (sounds.isNotEmpty()) {
            val audio = getSystemService(AudioManager::class.java)
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(SOUND).build().also { audio.requestAudioFocus(it) }
            sound(sounds)
        }
        if (ring.vibrate) try {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 400), 0), SOUND)
        } catch (_: RuntimeException) { }
    }

    /** Prueba de a uno: el tono elegido puede haberse borrado, o no poder leerse antes de desbloquear el teléfono. */
    private fun sound(options: List<Uri>) {
        if (options.isEmpty()) return
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(SOUND)
            next.setDataSource(this, options.first())
            next.isLooping = true
            next.setOnErrorListener { bad, _, _ -> if (player === bad) { player = null; bad.release(); sound(options.drop(1)) }; true }
            // Empieza bajo y sube. En una llamada queda bajo, porque suena pegado a la oreja.
            volume = FIRST_VOLUME
            next.setVolume(volume, volume)
            next.prepare()
            next.start()
            player = next
            handler.postDelayed(rise, 1_000)
        } catch (_: Exception) {
            next.release()
            sound(options.drop(1))
        }
    }

    private val rise = object : Runnable {
        override fun run() {
            val calling = getSystemService(AudioManager::class.java).mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }
            volume = if (calling) FIRST_VOLUME else (volume + 0.05f).coerceAtMost(1f)
            try { player?.setVolume(volume, volume) } catch (_: IllegalStateException) { }
            handler.postDelayed(this, 1_000)
        }
    }

    private fun silence() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
        try { getSystemService(Vibrator::class.java)?.cancel() } catch (_: RuntimeException) { }
    }

    private fun finish(ring: Ring, later: Boolean) {
        ringing = ringing - ring
        if (ring.kind == ClockReceiver.ALARM) {
            if (later) Clocks.alarms(this).firstOrNull { it.id == ring.id }?.let { Clocks.put(this, it.copy(snoozed = System.currentTimeMillis() + it.snooze * 60_000L)) }
            else Clocks.sync(this)
        } else if (later) Clocks.timers(this).firstOrNull { it.id == ring.id }?.let { Clocks.put(this, it.run(60_000)) }
        else Clocks.removeTimer(this, ring.id)
    }

    /** Nadie la apagó: se calla para no gastar la batería y deja un aviso. */
    private fun missed(ring: Ring) {
        finish(ring, later = false)
        Clocks.missed(this, ring.id, if (ring.kind == ClockReceiver.ALARM) "Alarma perdida: ${ring.detail}" else "Terminó el temporizador", if (ring.kind == ClockReceiver.ALARM) ring.title else ring.detail)
        val next = ringing.firstOrNull()
        if (next == null) stopSelf() else { show(next); play(next) }
    }

    override fun onDestroy() {
        silence()
        ringing = emptyList()
        if (wake?.isHeld == true) wake?.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "alarma"
        private const val ID = 9
        private const val RING = "sonar"
        const val STOP = "apagar"
        const val LATER = "posponer"
        private const val KIND = "tipo"
        private const val FIRST_VOLUME = 0.2f
        private const val LIMIT_MS = 10 * 60_000L
        private val SOUND: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        private var wake: PowerManager.WakeLock? = null

        /** Lo que suena ahora; lo primero es lo que se ve. Solo se toca en el hilo principal. */
        var ringing: List<Ring> = emptyList()
            private set

        fun has(kind: String, id: Int) = ringing.any { it.kind == kind && it.id == id }
        fun own(context: Context): Uri = Uri.parse("android.resource://${context.packageName}/${R.raw.tono_mapa_vivo}")
        fun later(ring: Ring) = if (ring.kind == ClockReceiver.ALARM) "Posponer ${ring.snooze} min" else "1 minuto más"
        fun stop(ring: Ring) = if (ring.kind == ClockReceiver.ALARM) "Apagar" else "Listo"
        fun order(context: Context, action: String, ring: Ring): Intent = Intent(context, RingService::class.java).setAction(action).putExtra(KIND, ring.kind).putExtra(ClockReceiver.ID, ring.id)

        fun ring(context: Context, kind: String, id: Int) {
            // El teléfono puede volver a dormirse antes de que arranque el servicio.
            if (wake?.isHeld != true) wake = context.applicationContext.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mapavivo:alarma").apply { setReferenceCounted(false) }
            wake?.acquire(LIMIT_MS + 60_000)
            try {
                context.startForegroundService(Intent(context, RingService::class.java).setAction(RING).putExtra(KIND, kind).putExtra(ClockReceiver.ID, id))
            } catch (_: RuntimeException) {
                wake?.release()
                Clocks.missed(context, id, if (kind == ClockReceiver.ALARM) "Sonó una alarma" else "Terminó el temporizador", "Android no dejó que sonara.")
            }
        }
    }
}

/** Pantalla de la alarma sonando. Aparece también sobre el bloqueo. */
class RingActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var time: TextView
    private lateinit var title: TextView
    private lateinit var detail: TextView
    /** El de arriba es lo que más se usa: posponer una alarma o dar por terminado un temporizador. */
    private lateinit var first: TextView
    private lateinit var second: TextView

    private fun dp(value: Int) = Ui.dp(this, value)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_ALARM
        val box = MiniUi.column(this).apply { setBackgroundColor(MiniUi.NAVY) }
        title = MiniUi.title(this, "", 40f, MiniUi.SOFT_PINK).apply { gravity = Gravity.CENTER; maxLines = 3 }
        time = MiniUi.title(this, "", 150f).apply { gravity = Gravity.CENTER; maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(60, 150, 2, android.util.TypedValue.COMPLEX_UNIT_SP) }
        detail = Ui.text(this, "", 18f, MiniUi.SUB).apply { gravity = Gravity.CENTER }
        first = MiniUi.button(this, "", main = true) { act(first = true) }.apply { textSize = 22f }
        second = MiniUi.button(this, "", main = false) { act(first = false) }.apply { textSize = 20f }
        box.addView(View(this), LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        box.addView(title, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        box.addView(time, LinearLayout.LayoutParams(Ui.MATCH, dp(170)))
        box.addView(detail, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        box.addView(View(this), LinearLayout.LayoutParams(Ui.MATCH, 0, 1.4f))
        box.addView(first, LinearLayout.LayoutParams(Ui.MATCH, dp(96)))
        box.addView(second, MiniUi.below(this, 14, dp(76)))
        MiniUi.edges(this, box) { top, bottom -> box.setPadding(dp(24), dp(24) + top, dp(24), dp(28) + bottom) }
        setContentView(box)
    }

    private fun act(first: Boolean) {
        RingService.ringing.firstOrNull()?.let {
            startService(RingService.order(this, if (first == (it.kind == ClockReceiver.ALARM)) RingService.LATER else RingService.STOP, it))
        }
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            val ring = RingService.ringing.firstOrNull() ?: run { finish(); return }
            time.show(Say.hour(this@RingActivity, LocalTime.now().hour, LocalTime.now().minute))
            title.show(ring.title.uppercase())
            detail.show(if (ring.kind == ClockReceiver.ALARM) LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale("es"))) else ring.detail)
            val alarm = ring.kind == ClockReceiver.ALARM
            first.show(if (alarm) RingService.later(ring) else RingService.stop(ring))
            second.show(if (alarm) RingService.stop(ring) else RingService.later(ring))
            handler.postDelayed(this, 250)
        }
    }

    override fun onStart() { super.onStart(); handler.post(tick) }
    override fun onStop() { handler.removeCallbacks(tick); super.onStop() }

    /** Atrás no la apaga ni la esconde: se elige con los botones. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { }
}
