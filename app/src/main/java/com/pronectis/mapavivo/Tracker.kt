package com.pronectis.mapavivo

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/** La salida en curso. El tiempo sale del reloj interno, así no lo mueve un cambio de hora. */
class LiveRun(val id: Long, val kind: RunKind, val goal: Int) {
    var meters = 0.0
    val parts = mutableListOf<MutableList<Pair<Double, Double>>>()
    /** Milisegundos en marcha al completar cada kilómetro. */
    val marks = mutableListOf<Long>()
    var banked = 0L
    private var since: Long? = null
    /** Recuperada de una app cerrada a la fuerza mientras estaba en marcha. */
    var cut = false
        private set
    val paused get() = since == null

    fun elapsedMs() = banked + (since?.let { SystemClock.elapsedRealtime() - it } ?: 0)
    fun seconds() = (elapsedMs() / 1000).toInt()

    fun go() {
        cut = false
        if (since != null) return
        since = SystemClock.elapsedRealtime()
        last = null
    }

    fun pause() {
        cut = false
        banked = elapsedMs()
        since = null
        last = null
    }

    private var last: Location? = null
    private var strange = 0
    /** Distancia y tiempo de los últimos tramos, para el ritmo del momento. */
    private val recent = ArrayDeque<Pair<Long, Double>>()

    /** Suma una posición; devuelve si completó un kilómetro. */
    fun add(here: Location): Boolean {
        if (paused || here.accuracy > MAX_ERROR) return false
        val before = last
        if (before == null) {
            parts += mutableListOf(here.latitude to here.longitude)
            last = here
            return false
        }
        val moved = before.distanceTo(here)
        // Parado, el GPS tiembla unos metros: eso no es distancia.
        if (moved < maxOf(MIN_STEP, here.accuracy * 0.4f)) return false
        val seconds = (here.elapsedRealtimeNanos - before.elapsedRealtimeNanos) / 1e9f
        if (seconds <= 0) return false
        if (moved / seconds > kind.maxSpeed) {
            // Un salto suelto se ignora. Si insiste, el error era el punto de antes: se sigue desde acá sin contar el salto.
            if (++strange >= 4) { strange = 0; last = here; parts += mutableListOf(here.latitude to here.longitude) }
            return false
        }
        strange = 0
        last = here
        parts.last() += here.latitude to here.longitude
        val km = (meters / 1000).toInt()
        meters += moved
        recent += elapsedMs() to meters
        while (recent.size > 2 && recent.last().first - recent.first().first > RECENT_MS) recent.removeFirst()
        if ((meters / 1000).toInt() == km) return false
        marks += elapsedMs()
        return true
    }

    /** Ritmo del último medio minuto, o null si no alcanza para saberlo. */
    fun paceNow(): String? {
        val from = recent.firstOrNull() ?: return null
        val to = recent.last()
        if (to.second - from.second < 25 || elapsedMs() - to.first > RECENT_MS) return null
        return Fmt.pace((to.first - from.first) / 1000.0, to.second - from.second).takeIf { it[0].isDigit() }
    }

    fun finish() = Run(id, kind, seconds(), meters.toInt(), goal, marks.mapIndexed { i, at -> ((at - (marks.getOrNull(i - 1) ?: 0)) / 1000).toInt() })

    fun toJson(): String = JSONObject().put("id", id).put("k", kind.name).put("g", goal).put("m", meters).put("ms", elapsedMs()).put("on", !paused || cut)
        .put("marks", JSONArray(marks)).put("t", Track.encode(parts)).toString()

    companion object {
        private const val MAX_ERROR = 30f
        private const val MIN_STEP = 4f
        private const val RECENT_MS = 30_000L

        fun fromJson(text: String): LiveRun = JSONObject(text).let { o ->
            LiveRun(o.getLong("id"), RunKind.valueOf(o.getString("k")), o.getInt("g")).apply {
                meters = o.getDouble("m")
                banked = o.getLong("ms")
                cut = o.optBoolean("on")
                o.getJSONArray("marks").let { a -> for (i in 0 until a.length()) marks += a.getLong(i) }
                Track.decode(o.getString("t")).forEach { parts += it.toMutableList() }
            }
        }
    }
}

/** Lo que comparten las pantallas y el servicio que sigue la salida. Todo corre en el hilo principal. */
object Tracker {
    var live: LiveRun? = null
        private set
    private val watchers = LinkedHashSet<() -> Unit>()
    private var read = false

    private fun file(context: Context) = File(context.filesDir, "salida_en_curso.json")

    /** La salida en curso; si la app se cerró en el medio, la recupera en pausa. */
    fun current(context: Context): LiveRun? {
        if (live == null && !read) {
            read = true
            live = try { file(context).takeIf { it.exists() }?.readText()?.let(LiveRun::fromJson) } catch (_: JSONException) { null }
                catch (_: RuntimeException) { null } catch (_: java.io.IOException) { null }
        }
        return live
    }

    fun watch(watcher: () -> Unit) { watchers += watcher }
    fun unwatch(watcher: () -> Unit) { watchers -= watcher }
    fun changed() = watchers.toList().forEach { it() }

    fun store(context: Context) {
        val run = live ?: return
        try {
            val temp = File(context.filesDir, "salida_en_curso.tmp")
            temp.writeText(run.toJson())
            temp.renameTo(file(context))
        } catch (_: java.io.IOException) { }
    }

    fun start(context: Context, kind: RunKind, goal: Int) {
        live = LiveRun(System.currentTimeMillis(), kind, goal).apply { go() }
        store(context)
        context.startForegroundService(Intent(context, TrackService::class.java))
        changed()
    }

    fun toggle(context: Context) {
        val run = current(context) ?: return
        if (run.paused) run.go() else run.pause()
        store(context)
        // También lo prende de nuevo si la app se había cerrado.
        context.startForegroundService(Intent(context, TrackService::class.java))
        changed()
    }

    /** Termina; devuelve la salida guardada, o null si se descartó. */
    fun finish(context: Context, keep: Boolean): Run? {
        val run = current(context) ?: return null
        run.pause()
        val done = if (keep) run.finish().also { Workouts(context).add(it, Track.encode(run.parts)) } else null
        live = null
        file(context).delete()
        context.stopService(Intent(context, TrackService::class.java))
        changed()
        return done
    }
}

/** Mantiene el GPS con la pantalla apagada o con otra app abierta, y muestra la salida en las notificaciones. */
class TrackService : Service() {
    private var stored = 0L
    private var shown = 0L
    private var listening = false
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val run = Tracker.live ?: return
            val context = this@TrackService
            var reached = false
            for (here in result.locations) {
                val before = run.meters
                val km = run.add(here)
                Fog.visit(context, here, run.kind.maxSpeed.coerceIn(7f, 12f))
                if (run.goal > 0 && before < run.goal && run.meters >= run.goal) reached = true
                else if (km) buzz(longArrayOf(0, 250))
            }
            if (reached) buzz(longArrayOf(0, 400, 150, 400, 150, 700))
            result.lastLocation?.let { Prefs(context).saveFix(it.latitude, it.longitude) }
            val now = SystemClock.elapsedRealtime()
            if (now - stored > STORE_MS) { stored = now; Tracker.store(context) }
            if (now - shown > SHOW_MS) { shown = now; notifications().notify(ID, notification(run)) }
            Tracker.changed()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val run = Tracker.current(this)
        // Sin intent, es Android que vuelve a prender el servicio después de cerrar la app: si estaba en marcha, sigue.
        if (intent == null && run?.cut == true) {
            run.go()
            Tracker.changed()
        } else if (intent?.action == TOGGLE && run != null) {
            if (run.paused) run.go() else run.pause()
            Tracker.store(this)
            Tracker.changed()
        }
        notifications().createNotificationChannel(NotificationChannel(CHANNEL, "Entrenamiento", NotificationManager.IMPORTANCE_LOW))
        try {
            val note = notification(run)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(ID, note)
        } catch (_: RuntimeException) {
            // Android no lo dejó seguir en segundo plano: la salida queda en pausa y guardada.
            run?.pause()
            Tracker.store(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (run == null) { stopSelf(); return START_NOT_STICKY }
        listen()
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        if (listening || !LocationHelper.hasPermission(this)) return
        listening = true
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000).setMinUpdateIntervalMillis(1_000).build()
        LocationServices.getFusedLocationProviderClient(this).requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    override fun onDestroy() {
        LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(callback)
        super.onDestroy()
    }

    private fun notifications() = getSystemService(NotificationManager::class.java)

    private fun notification(run: LiveRun?): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, RunActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val toggle = PendingIntent.getForegroundService(this, 2, Intent(this, TrackService::class.java).setAction(TOGGLE), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, CHANNEL).setSmallIcon(run?.kind?.glyph ?: R.drawable.l_run).setColor(Ui.PINK).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_WORKOUT)
        if (run == null) return builder.setContentTitle("Entrenamiento").build()
        val goal = if (run.goal > 0) " de ${Fmt.goal(run.goal)}" else ""
        builder.setContentTitle(if (run.paused) "En pausa · ${Fmt.time(run.seconds())}" else run.kind.title)
            .setContentText("${Fmt.km(run.meters)} km$goal · ${Fmt.pace(run.seconds().toDouble(), run.meters)} min/km")
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.l_run), if (run.paused) "Seguir" else "Pausar", toggle).build())
        if (!run.paused) builder.setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - run.elapsedMs())
        return builder.build()
    }

    private fun buzz(pattern: LongArray) {
        try { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(pattern, -1)) } catch (_: RuntimeException) { }
    }

    companion object {
        private const val CHANNEL = "entrenar"
        private const val ID = 7
        private const val TOGGLE = "pausa"
        private const val STORE_MS = 10_000L
        private const val SHOW_MS = 4_000L

        fun canStart(context: Context) = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}
