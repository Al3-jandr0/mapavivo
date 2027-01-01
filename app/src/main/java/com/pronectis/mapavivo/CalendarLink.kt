package com.pronectis.mapavivo

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.Executors

/** Algo de la agenda en un día. [time] es null si dura todo el día. */
class AgendaEvent(val id: Long, val day: LocalDate, val time: LocalTime?, val title: String, val color: Int)

class PhoneCalendar(val id: Long, val name: String, val account: String)

/**
 * El calendario del teléfono, donde la app de Google Calendar deja lo de la cuenta. Así no hace falta iniciar sesión acá.
 * Lee la agenda para mostrarla y, si se elige un calendario, mantiene ahí las misiones con fecha y las rutinas.
 */
object CalendarLink {
    private const val SHOW = "ver"
    private const val TARGET = "destino"
    /** Por cada misión pasada: su evento y cómo estaba. */
    private const val LINKS = "eventos"
    private val worker = Executors.newSingleThreadExecutor()

    private fun sp(context: Context) = context.applicationContext.getSharedPreferences("calendario", Context.MODE_PRIVATE)

    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    fun allowed(context: Context) = PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun showing(context: Context) = sp(context).getBoolean(SHOW, false) && allowed(context)
    fun show(context: Context, on: Boolean) = sp(context).edit().putBoolean(SHOW, on).apply()

    /** El calendario que recibe las misiones; 0 si ninguno. */
    fun target(context: Context) = sp(context).getLong(TARGET, 0)

    /** Al cambiar de calendario, o con 0, primero se borra del anterior lo que puso la app. */
    fun setTarget(context: Context, id: Long) {
        if (id == target(context)) return
        sp(context).edit().putLong(TARGET, id).apply()
        worker.execute { guarded { clear(context) } }
        sync(context)
    }

    private inline fun guarded(run: () -> Unit) {
        // El calendario es de otra app: que falle o cambie el permiso no puede cerrar esta.
        try { run() } catch (e: RuntimeException) { Log.w("MapaVivo", "calendario", e) }
    }

    /** Los calendarios en los que se puede escribir. */
    fun calendars(context: Context): List<PhoneCalendar> {
        val found = mutableListOf<PhoneCalendar>()
        if (allowed(context)) guarded {
            context.contentResolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME),
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR}", null, "${Calendars.IS_PRIMARY} DESC")?.use { c ->
                while (c.moveToNext()) found += PhoneCalendar(c.getLong(0), c.getString(1) ?: "Calendario", c.getString(2).orEmpty())
            }
        }
        return found
    }

    /** Lo de la agenda entre dos días incluidos, sin lo que pasó esta app. No usar en el hilo principal. */
    fun events(context: Context, from: LocalDate, to: LocalDate): List<AgendaEvent> {
        val found = mutableListOf<AgendaEvent>()
        if (showing(context)) guarded {
            val zone = ZoneId.systemDefault()
            val mine = links(context).let { all -> all.keys().asSequence().map { all.getJSONObject(it).getLong("e") }.toSet() }
            val uri = Instances.CONTENT_URI.buildUpon().also {
                // Un día de más a cada lado: lo de todo el día está en hora universal.
                ContentUris.appendId(it, from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
                ContentUris.appendId(it, to.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli())
            }.build()
            context.contentResolver.query(uri, arrayOf(Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.TITLE, Instances.DISPLAY_COLOR),
                "${Instances.VISIBLE} = 1", null, Instances.BEGIN)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    if (id in mine) continue
                    val allDay = c.getInt(3) == 1
                    val at = Instant.ofEpochMilli(c.getLong(1)).atZone(if (allDay) ZoneOffset.UTC else zone)
                    val end = Instant.ofEpochMilli((c.getLong(2) - 1).coerceAtLeast(c.getLong(1))).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()
                    var day = maxOf(at.toLocalDate(), from)
                    while (day <= minOf(end, to)) {
                        found += AgendaEvent(id, day, if (allDay || day != at.toLocalDate()) null else at.toLocalTime(), c.getString(4)?.takeIf { it.isNotBlank() } ?: "(Sin título)", c.getInt(5) or 0xFF000000.toInt())
                        day = day.plusDays(1)
                    }
                }
            }
        }
        return found.sortedWith(compareBy({ it.day }, { it.time ?: LocalTime.MIN }))
    }

    // --- Pasar misiones ---

    private fun links(context: Context): JSONObject = try { JSONObject(sp(context).getString(LINKS, null) ?: "{}") } catch (_: JSONException) { JSONObject() }
    private fun saveLinks(context: Context, links: JSONObject) = sp(context).edit().putString(LINKS, links.toString()).commit()

    private fun clear(context: Context) {
        val links = links(context)
        links.keys().forEach { context.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, links.getJSONObject(it).getLong("e")), null, null) }
        saveLinks(context, JSONObject())
    }

    private class Wanted(val title: String, val day: LocalDate, val rule: String?, val done: Boolean) { val state get() = "$title|$day|$rule|$done" }

    /** Deja el calendario elegido igual que las misiones. Corre aparte y no hace nada si no se eligió ninguno. */
    fun sync(context: Context) {
        val app = context.applicationContext
        if (target(app) == 0L || !allowed(app)) return
        worker.execute { guarded { copy(app) } }
    }

    private fun copy(context: Context) {
        val calendar = target(context)
        if (calendar == 0L) return
        val wanted = LinkedHashMap<String, Wanted>()
        MissionStore.all(context).forEach { m -> if (m.due != null) wanted["m${m.id}"] = Wanted(m.title, m.due, null, m.done) }
        RoutineStore.all(context).forEach { r ->
            val first = generateSequence(r.start) { it.plusDays(1) }.take(32).firstOrNull { r.repeat.falls(it) } ?: return@forEach
            wanted["r${r.id}"] = Wanted(r.title, first, rule(r.repeat), false)
        }
        val links = links(context)
        val resolver = context.contentResolver
        links.keys().asSequence().toList().filter { it !in wanted }.forEach { key ->
            val link = links.getJSONObject(key)
            // Lo cumplido queda en el calendario aunque se limpie la lista.
            if (!link.optBoolean("c")) resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, link.getLong("e")), null, null)
            links.remove(key)
        }
        for ((key, w) in wanted) {
            val old = links.optJSONObject(key)
            if (old?.getString("s") == w.state) continue
            val values = ContentValues().apply {
                val start = w.day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                put(Events.TITLE, if (w.done) "✓ ${w.title}" else w.title)
                put(Events.DTSTART, start)
                put(Events.ALL_DAY, 1)
                put(Events.EVENT_TIMEZONE, "UTC")
                // Android pide el final a lo que pasa una vez y la duración a lo que se repite.
                if (w.rule == null) put(Events.DTEND, start + 86_400_000L) else { put(Events.DURATION, "P1D"); put(Events.RRULE, w.rule) }
                put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
            }
            val changed = old != null && resolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, old.getLong("e")), values, null, null) > 0
            val id = if (changed) old!!.getLong("e") else resolver.insert(Events.CONTENT_URI, values.apply { put(Events.CALENDAR_ID, calendar) })?.let(ContentUris::parseId) ?: continue
            links.put(key, JSONObject().put("e", id).put("s", w.state).put("c", w.done))
            saveLinks(context, links) // Uno por uno: si se corta acá, no queda un evento sin dueño.
        }
        saveLinks(context, links)
    }

    private fun rule(repeat: Repeat) = when {
        repeat.month == 31 -> "FREQ=MONTHLY;BYMONTHDAY=-1"
        repeat.month > 0 -> "FREQ=MONTHLY;BYMONTHDAY=${repeat.month}"
        repeat.days.size == 7 -> "FREQ=DAILY"
        else -> "FREQ=WEEKLY;BYDAY=" + repeat.days.sorted().joinToString(",") { it.name.take(2) }
    }
}
