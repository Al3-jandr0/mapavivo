package com.pronectis.mapavivo

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Calendar

/**
 * Una alarma. [days]: un bit por día, de lunes a domingo; en cero suena una sola vez, el [day].
 * [fired]: hasta qué momento ya sonó o no corresponde que suene, para que nunca suene dos veces por lo mismo.
 */
data class Alarm(
    val id: Int, val hour: Int, val minute: Int, val days: Int = 0, val name: String = "", val on: Boolean = true,
    val vibrate: Boolean = true, val sound: String = "", val snooze: Int = 10, val day: Long = 0, val snoozed: Long = 0, val fired: Long = 0,
) {
    /** Prendida desde ahora: si es de una sola vez, para la próxima vez que sea esa hora. */
    fun armed(now: ZonedDateTime = ZonedDateTime.now()): Alarm {
        val today = now.toLocalDate()
        val passed = !ZonedDateTime.of(today, LocalTime.of(hour, minute), now.zone).isAfter(now)
        return copy(on = true, snoozed = 0, day = today.plusDays(if (passed) 1 else 0).toEpochDay(), fired = now.toInstant().toEpochMilli())
    }

    /** La primera vez que suena después de [after]; null si está apagada o ya pasó. */
    fun next(after: ZonedDateTime): ZonedDateTime? {
        if (!on) return null
        val dates = if (days == 0) listOf(LocalDate.ofEpochDay(day))
            else (-1L..7L).map { after.toLocalDate().plusDays(it) }.filter { days shr (it.dayOfWeek.value - 1) and 1 == 1 }
        return dates.map { ZonedDateTime.of(it, LocalTime.of(hour, minute), after.zone) }.firstOrNull { it.isAfter(after) }
    }

    /** Cuándo va a sonar, contando si está pospuesta. */
    fun upcoming(now: ZonedDateTime = ZonedDateTime.now()): Long? =
        listOfNotNull(snoozed.takeIf { it > now.toInstant().toEpochMilli() }, next(now)?.toInstant()?.toEpochMilli()).minOrNull()

    fun repeat(): String = when (days) {
        0 -> if (!on) "Una vez" else if (day == LocalDate.now().toEpochDay()) "Hoy" else "Mañana"
        0b1111111 -> "Todos los días"
        0b0011111 -> "Lunes a viernes"
        0b1100000 -> "Fines de semana"
        else -> DAYS.filterIndexed { i, _ -> days shr i and 1 == 1 }.joinToString(", ")
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("h", hour).put("m", minute).put("dias", days).put("nombre", name).put("on", on)
        .put("vibra", vibrate).put("tono", sound).put("pos", snooze).put("dia", day).put("hasta", snoozed).put("sono", fired)

    companion object {
        val DAYS = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")
        /** Valores de [sound] que no son la dirección de un tono. */
        const val OWN = "mapa-vivo"
        const val SILENT = "silencio"

        fun fromJson(o: JSONObject) = Alarm(o.getInt("id"), o.getInt("h"), o.getInt("m"), o.getInt("dias") and 0b1111111, o.getString("nombre"), o.getBoolean("on"),
            o.getBoolean("vibra"), o.getString("tono"), o.getInt("pos").coerceIn(1, 60), o.getLong("dia"), o.getLong("hasta"), o.getLong("sono"))
            .also { require(it.hour in 0..23 && it.minute in 0..59 && it.id in 1 until MAX_ID) }
        const val MAX_ID = 1_000_000
    }
}

/**
 * Un temporizador. En marcha cuenta con el reloj interno ([end]), que no salta si cambia la hora;
 * [wall] es lo mismo en hora común, para seguir después de reiniciar el teléfono.
 */
data class Timer(val id: Int, val total: Long, val on: Boolean, val end: Long, val wall: Long, val rest: Long) {
    fun left(): Long = if (on) end - SystemClock.elapsedRealtime() else rest
    fun run(ms: Long) = copy(on = true, end = SystemClock.elapsedRealtime() + ms, wall = System.currentTimeMillis() + ms)
    fun pause() = copy(on = false, rest = left().coerceAtLeast(0))
    fun toJson(): JSONObject = JSONObject().put("id", id).put("total", total).put("on", on).put("fin", end).put("hora", wall).put("resta", rest)

    companion object {
        fun fromJson(o: JSONObject) = Timer(o.getInt("id"), o.getLong("total"), o.getBoolean("on"), o.getLong("fin"), o.getLong("hora"), o.getLong("resta"))
    }
}

/** El cronómetro: lo ya contado en [done] más lo que va desde [start]. [laps] guarda el total al marcar cada vuelta. */
data class Watch(val on: Boolean = false, val start: Long = 0, val wall: Long = 0, val done: Long = 0, val laps: List<Long> = emptyList()) {
    fun total(): Long = done + if (on) (SystemClock.elapsedRealtime() - start).coerceAtLeast(0) else 0
    fun toggle() = if (on) copy(on = false, done = total()) else copy(on = true, start = SystemClock.elapsedRealtime(), wall = System.currentTimeMillis())
    fun toJson(): JSONObject = JSONObject().put("on", on).put("desde", start).put("hora", wall).put("ya", done).put("vueltas", JSONArray(laps))

    companion object {
        fun fromJson(o: JSONObject) = Watch(o.getBoolean("on"), o.getLong("desde"), o.getLong("hora"), o.getLong("ya"), o.getJSONArray("vueltas").let { a -> (0 until a.length()).map { a.getLong(it) } })
    }
}

/**
 * Lo que guarda y programa la miniapp de reloj. Está en la memoria que se puede leer antes de desbloquear el teléfono:
 * si se reinicia de noche, las alarmas suenan igual.
 */
object Clocks {
    private const val ALARMS = "alarmas"
    private const val TIMERS = "temporizadores"
    private const val WATCH = "cronometro"
    private const val BOOT = "arranque"
    private const val LAST_ID = "ultimo_id"
    private const val CHANNEL = "reloj"
    private const val MISSED = "reloj_perdidas"
    private const val WATCH_NOTE = 30
    private const val TIMER_NOTE = 2_000_000
    private const val MISSED_NOTE = 4_000_000
    /** Si el teléfono se estaba reiniciando a la hora de una alarma, suena igual hasta este rato después. */
    private const val GRACE_MS = 5 * 60_000L

    fun sp(context: Context): SharedPreferences = context.createDeviceProtectedStorageContext().getSharedPreferences("reloj", Context.MODE_PRIVATE)

    private fun <T> list(context: Context, key: String, read: (JSONObject) -> T): List<T> = try {
        JSONArray(sp(context).getString(key, "[]")).let { a -> (0 until a.length()).map { read(a.getJSONObject(it)) } }
    } catch (_: JSONException) { emptyList() } catch (_: IllegalArgumentException) { emptyList() }

    fun newId(context: Context): Int = (sp(context).getInt(LAST_ID, 0) % (Alarm.MAX_ID - 1) + 1).also { sp(context).edit().putInt(LAST_ID, it).apply() }

    // --- Alarmas ---

    fun alarms(context: Context): List<Alarm> = list(context, ALARMS, Alarm::fromJson)

    fun put(context: Context, alarm: Alarm) {
        store(context, (alarms(context).filter { it.id != alarm.id } + alarm))
        sync(context)
    }

    fun remove(context: Context, id: Int) {
        store(context, alarms(context).filter { it.id != id })
        plan(context, ClockReceiver.ALARM, id, null)
        plan(context, ClockReceiver.SNOOZE, id, null)
    }

    private fun store(context: Context, all: List<Alarm>) =
        sp(context).edit().putString(ALARMS, JSONArray(all.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id })).map { it.toJson() }).toString()).apply()

    // --- Temporizadores y cronómetro ---

    fun timers(context: Context): List<Timer> = list(context, TIMERS, Timer::fromJson)

    fun put(context: Context, timer: Timer) {
        val all = timers(context)
        storeTimers(context, if (all.any { it.id == timer.id }) all.map { if (it.id == timer.id) timer else it } else all + timer)
        sync(context)
    }

    fun removeTimer(context: Context, id: Int) {
        storeTimers(context, timers(context).filter { it.id != id })
        plan(context, ClockReceiver.TIMER, id, null)
        notes(context)
    }

    private fun storeTimers(context: Context, all: List<Timer>) = sp(context).edit().putString(TIMERS, JSONArray(all.map { it.toJson() }).toString()).apply()

    fun watch(context: Context): Watch = try { sp(context).getString(WATCH, null)?.let { Watch.fromJson(JSONObject(it)) } ?: Watch() } catch (_: JSONException) { Watch() }
    fun put(context: Context, watch: Watch) = sp(context).edit().putString(WATCH, watch.toJson().toString()).apply()

    // --- Programar ---

    /**
     * Deja programado en Android todo lo que tiene que sonar. Se puede llamar las veces que haga falta: al abrir la app, al reiniciar,
     * al actualizarla y si cambia la hora, porque en esos casos Android puede haber olvidado las alarmas.
     */
    fun sync(context: Context) {
        val now = ZonedDateTime.now()
        val ms = now.toInstant().toEpochMilli()
        val from = { a: Alarm -> now.minusNanos((ms - maxOf(ms - GRACE_MS, minOf(a.fired, ms))) * 1_000_000) }
        val old = alarms(context)
        val all = old.map { a ->
            a.copy(on = a.on && a.next(from(a)) != null, snoozed = if (a.snoozed < ms - GRACE_MS) 0 else a.snoozed, fired = minOf(a.fired, ms))
        }
        if (all != old) store(context, all)
        all.forEach { a ->
            if (RingService.has(ClockReceiver.ALARM, a.id)) return@forEach
            plan(context, ClockReceiver.ALARM, a.id, a.next(from(a))?.toInstant()?.toEpochMilli())
            plan(context, ClockReceiver.SNOOZE, a.id, a.snoozed.takeIf { it > 0 })
        }
        rebase(context)
        timers(context).forEach { t ->
            if (RingService.has(ClockReceiver.TIMER, t.id)) return@forEach
            if (t.on && t.left() < -GRACE_MS) { removeTimer(context, t.id); missed(context, TIMER_NOTE + t.id, "Terminó el temporizador de ${Say.span(t.total)}", "El teléfono estaba apagado.") }
            else plan(context, ClockReceiver.TIMER, t.id, t.end.takeIf { t.on })
        }
        notes(context)
    }

    /** El reloj interno vuelve a cero al reiniciar: ahí manda la hora común. Si no se reinició, al revés. */
    private fun rebase(context: Context) {
        val sp = sp(context)
        val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        val restarted = sp.getInt(BOOT, boot) != boot
        val gap = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val timers = timers(context)
        val fixed = timers.map { if (!it.on) it else if (restarted) it.copy(end = it.wall - gap) else it.copy(wall = it.end + gap) }
        if (fixed != timers) storeTimers(context, fixed)
        watch(context).takeIf { it.on }?.let { put(context, if (restarted) it.copy(start = it.wall - gap) else it.copy(wall = it.start + gap)) }
        if (sp.getInt(BOOT, -1) != boot) sp.edit().putInt(BOOT, boot).apply()
    }

    fun canPlan(context: Context) = android.os.Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** [at] es hora común para las alarmas y reloj interno para los temporizadores; null la quita. */
    private fun plan(context: Context, kind: String, id: Int, at: Long?) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ClockReceiver::class.java).setAction(kind).putExtra(ClockReceiver.ID, id).putExtra(ClockReceiver.AT, at ?: 0L)
        val code = id + when (kind) { ClockReceiver.ALARM -> 0; ClockReceiver.SNOOZE -> Alarm.MAX_ID; else -> 2 * Alarm.MAX_ID }
        val fire = PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (at == null) { manager.cancel(fire); return }
        try {
            // setAlarmClock es lo que Android respeta siempre, pero se anuncia como "próxima alarma": un temporizador no lo es.
            if (kind == ClockReceiver.TIMER) manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, fire)
            else manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, ClockActivity.open(context, ClockActivity.ALARMS)), fire)
        } catch (_: SecurityException) { } // Android 12 deja sacar el permiso: la pantalla lo avisa.
    }

    // --- Avisos ---

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    /** Temporizadores y cronómetro en las notificaciones mientras la miniapp no está a la vista. */
    fun notes(context: Context) {
        val manager = manager(context)
        val timers = timers(context)
        val watch = watch(context)
        val wanted = if (ClockActivity.visible) emptySet() else
            timers.filter { !RingService.has(ClockReceiver.TIMER, it.id) && it.left() > 0 }.map { TIMER_NOTE + it.id }.toSet() + if (watch.total() > 0) setOf(WATCH_NOTE) else emptySet()
        manager.activeNotifications.filter { it.notification.channelId == CHANNEL && it.id !in wanted }.forEach { manager.cancel(it.id) }
        if (wanted.isEmpty()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Cronómetro y temporizador", NotificationManager.IMPORTANCE_LOW))
        fun build(tab: Int, icon: Int) = Notification.Builder(context, CHANNEL).setSmallIcon(icon).setColor(Ui.PINK).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(ClockActivity.open(context, tab))
        fun Notification.Builder.act(label: String, kind: String, id: Int) = addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.l_clock), label,
            PendingIntent.getBroadcast(context, id, Intent(context, ClockReceiver::class.java).setAction(kind).putExtra(ClockReceiver.ID, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build())
        timers.filter { TIMER_NOTE + it.id in wanted }.forEach { t ->
            val note = build(ClockActivity.TIMERS, R.drawable.l_clock).setContentTitle(if (t.on) "Temporizador de ${Say.span(t.total)}" else "En pausa · quedan ${Say.count(t.left())}")
            if (t.on) note.setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true).setWhen(t.wall)
            note.act(if (t.on) "Pausar" else "Seguir", ClockReceiver.TIMER_TOGGLE, t.id).act("Quitar", ClockReceiver.TIMER_REMOVE, t.id)
            manager.notify(TIMER_NOTE + t.id, note.build())
        }
        if (WATCH_NOTE in wanted) {
            val note = build(ClockActivity.WATCH, R.drawable.l_clock).setContentTitle(if (watch.on) "Cronómetro" else "Cronómetro en pausa · ${Say.count(watch.total())}")
            if (watch.on) note.setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - watch.total())
            manager.notify(WATCH_NOTE, note.act(if (watch.on) "Pausar" else "Seguir", ClockReceiver.WATCH_TOGGLE, WATCH_NOTE).build())
        }
    }

    fun missed(context: Context, id: Int, title: String, detail: String) {
        manager(context).createNotificationChannel(NotificationChannel(MISSED, "Alarmas perdidas", NotificationManager.IMPORTANCE_DEFAULT))
        manager(context).notify(MISSED_NOTE + id, Notification.Builder(context, MISSED).setSmallIcon(R.drawable.l_clock).setColor(Ui.PINK).setContentTitle(title).setContentText(detail)
            .setContentIntent(ClockActivity.open(context, ClockActivity.ALARMS)).setAutoCancel(true).build())
    }

    // --- Copia de seguridad ---

    fun export(context: Context): JSONObject = JSONObject().put("alarmas", JSONArray(alarms(context).map { it.copy(snoozed = 0).toJson() }))

    /** Falla si algo no se puede leer, antes de tocar nada. */
    fun check(data: JSONObject) = data.getJSONArray("alarmas").let { a -> for (i in 0 until a.length()) Alarm.fromJson(a.getJSONObject(i)) }

    fun restore(context: Context, data: JSONObject) {
        alarms(context).forEach { remove(context, it.id) }
        val list = data.getJSONArray("alarmas")
        store(context, (0 until list.length()).map { i -> Alarm.fromJson(list.getJSONObject(i)).copy(id = newId(context)).let { if (it.on) it.armed() else it } })
        sync(context)
    }
}

/** Horas y duraciones dichas como en el teléfono. */
object Say {
    fun hour(context: Context, hour: Int, minute: Int): String = DateFormat.getTimeFormat(context).format(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }.time)
    fun hour(context: Context, at: Long): String = DateFormat.getTimeFormat(context).format(java.util.Date(at))

    /** Lo que falta, redondeado para arriba: un temporizador de 5 minutos empieza en 5:00 y suena al llegar a 0:00. */
    fun count(ms: Long): String = Fmt.time(((ms.coerceAtLeast(0) + 999) / 1000).toInt())

    /** "1 h 30 min", "45 s". */
    fun span(ms: Long): String {
        val s = ms / 1000
        return listOfNotNull((s / 3600).takeIf { it > 0 }?.let { "$it h" }, (s / 60 % 60).takeIf { it > 0 }?.let { "$it min" }, (s % 60).takeIf { it > 0 }?.let { "$it s" }).joinToString(" ").ifEmpty { "0 s" }
    }

    /** Cuánto falta para una alarma, sin segundos. */
    fun until(ms: Long): String {
        val m = (ms + 59_999) / 60_000
        return if (m <= 1) "menos de un minuto" else listOfNotNull((m / 1440).takeIf { it > 0 }?.let { if (it == 1L) "1 día" else "$it días" },
            (m / 60 % 24).takeIf { it > 0 }?.let { "$it h" }, (m % 60).takeIf { it > 0 }?.let { "$it min" }).joinToString(" ")
    }
}

/** Recibe de Android las horas cumplidas, los reinicios y los botones de las notificaciones. */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(ID, 0)
        when (intent.action) {
            ALARM -> {
                val alarm = Clocks.alarms(context).firstOrNull { it.id == id } ?: return
                val at = intent.getLongExtra(AT, 0)
                if (at <= alarm.fired) return
                RingService.ring(context, ALARM, id)
                Clocks.put(context, alarm.copy(fired = at, snoozed = 0, on = alarm.days != 0))
            }
            SNOOZE -> {
                val alarm = Clocks.alarms(context).firstOrNull { it.id == id && it.snoozed > 0 } ?: return
                RingService.ring(context, ALARM, id)
                Clocks.put(context, alarm.copy(snoozed = 0))
            }
            TIMER -> if (Clocks.timers(context).any { it.id == id && it.on && it.left() <= EARLY_MS }) { RingService.ring(context, TIMER, id); Clocks.notes(context) }
            TIMER_TOGGLE -> Clocks.timers(context).firstOrNull { it.id == id }?.let { Clocks.put(context, if (it.on) it.pause() else it.run(it.rest)) }
            TIMER_REMOVE -> Clocks.removeTimer(context, id)
            WATCH_TOGGLE -> { Clocks.put(context, Clocks.watch(context).toggle()); Clocks.notes(context) }
            else -> Clocks.sync(context)
        }
    }

    companion object {
        const val ALARM = "alarma"
        const val SNOOZE = "pospuesta"
        const val TIMER = "temporizador"
        const val TIMER_TOGGLE = "temporizador-pausa"
        const val TIMER_REMOVE = "temporizador-quitar"
        const val WATCH_TOGGLE = "cronometro-pausa"
        const val ID = "id"
        const val AT = "at"
        private const val EARLY_MS = 500L
    }
}
