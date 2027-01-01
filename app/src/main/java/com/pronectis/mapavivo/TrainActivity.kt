package com.pronectis.mapavivo

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Miniapp de entrenamiento: salir con GPS, rutinas de gimnasio y lo que ya hiciste. */
class TrainActivity : Activity() {
    private lateinit var store: Workouts
    private lateinit var box: LinearLayout
    private var allHistory = false

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Workouts(this)
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(MiniUi.NAVY); addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(16) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
    }

    override fun onResume() { super.onResume(); paint() }

    private fun paint() {
        box.removeAllViews()
        box.addView(MiniUi.title(this, "ENTRENAR", 40f))
        box.addView(MiniUi.week(this, store.week()), MiniUi.below(this, 18))

        box.addView(MiniUi.label(this, "Salir"), MiniUi.below(this, 28))
        val live = Tracker.current(this)
        if (live != null) {
            box.addView(MiniUi.item(this, live.kind.glyph, if (live.paused) "Salida en pausa" else "Salida en curso",
                "${Fmt.km(live.meters)} km · ${Fmt.time(live.seconds())}", main = true) { openRun() }, MiniUi.below(this, 12))
        } else {
            var kind = RunKind.entries.firstOrNull { it.name == store.sp.getString(LAST_KIND, null) } ?: RunKind.CORRER
            var goal = store.sp.getInt(LAST_GOAL, 0)
            box.addView(Ui.chips(this, RunKind.entries.map { it.title }, kind.ordinal) { kind = RunKind.entries[it] }, MiniUi.below(this, 12))
            val goals = (listOf(0, 2000, 3000, 5000, 10_000) + goal).distinct()
            box.addView(Ui.chips(this, goals.map { if (it == 0) "Sin meta" else Fmt.goal(it) } + "Otra", goals.indexOf(goal)) {
                if (it < goals.size) goal = goals[it] else askGoal(goal)
            }, MiniUi.below(this, 10))
            box.addView(MiniUi.button(this, "Empezar", main = true) {
                store.sp.edit().putString(LAST_KIND, kind.name).putInt(LAST_GOAL, goal).apply()
                start(kind, goal)
            }, MiniUi.below(this, 14))
        }

        box.addView(MiniUi.label(this, "Gimnasio"), MiniUi.below(this, 30))
        GymNow.load(this)?.let { now ->
            box.addView(MiniUi.item(this, R.drawable.l_dumbbell, "Seguir con ${now.routine.name}", "${now.done} series hechas", main = true) {
                startActivity(Intent(this, GymActivity::class.java))
            }, MiniUi.below(this, 12))
        }
        store.routines().forEach { routine ->
            box.addView(MiniUi.item(this, R.drawable.l_dumbbell, routine.name, count(routine.exercises.size, "ejercicio")) { openRoutine(routine) }, MiniUi.below(this, 10))
        }
        val add = LinearLayout(this)
        add.addView(MiniUi.button(this, "Nueva rutina", main = false) { RoutineSheet.edit(this, null, ::paint) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        if (store.routines().isEmpty()) add.addView(MiniUi.button(this, "Usar un ejemplo", main = false) { store.put(Routine.sample()); paint() },
            LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        box.addView(add, MiniUi.below(this, 10))

        val done = (store.runs().map { it.id to { runRow(it) } } + store.sessions().map { it.id to { gymRow(it) } }).sortedByDescending { it.first }
        if (done.isEmpty()) return
        box.addView(MiniUi.label(this, "Lo que hiciste"), MiniUi.below(this, 30))
        done.take(if (allHistory) done.size else SHORT).forEach { (_, row) -> box.addView(row(), MiniUi.below(this, 10)) }
        if (!allHistory && done.size > SHORT) box.addView(MiniUi.button(this, "Ver todo (${done.size})", main = false) { allHistory = true; paint() }, MiniUi.below(this, 10))
    }

    private fun day(id: Long): String {
        val date = Instant.ofEpochMilli(id).atZone(ZoneId.systemDefault()).toLocalDate()
        return if (date == LocalDate.now()) "Hoy" else if (date == LocalDate.now().minusDays(1)) "Ayer"
            else date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale("es", "AR")))
    }

    private fun runRow(run: Run) = MiniUi.item(this, run.kind.glyph, "${run.kind.title} ${Fmt.km(run.meters.toDouble())} km",
        "${day(run.id)} · ${Fmt.time(run.seconds)} · ${Fmt.pace(run.seconds.toDouble(), run.meters.toDouble())} min/km") {
        startActivity(Intent(this, RunActivity::class.java).putExtra(RunActivity.EXTRA_ID, run.id))
    }

    private fun gymRow(session: GymSession) = MiniUi.item(this, R.drawable.l_dumbbell, session.name,
        listOfNotNull(day(session.id), Fmt.time(session.seconds), "${session.sets} series", if (session.volume > 0) "${session.volume} kg movidos" else null).joinToString(" · ")) {
        Ui.sheet(this, session.name, 0.5f, dim = true) { dialog, sheet ->
            Player(this).ofGym(session.id)?.let {
                sheet.addView(Ui.text(this, "Si la borrás, se descuentan los ${it.respect} de respeto que te dio.", 14f, Ui.MUTED).apply { setPadding(0, 0, 0, dp(14)) })
            }
            sheet.addView(Ui.wideButton(this, "Borrar del historial", Ui.FIELD, Ui.PINK) { store.removeSession(session.id); dialog.dismiss(); paint() })
        }
    }

    // --- Salir ---

    private fun askGoal(now: Int) = Ui.sheet(this, "Meta", 0.6f, dim = true) { dialog, sheet ->
        val field = Ui.field(this, "Kilómetros, por ejemplo 7,5").apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        }
        sheet.addView(field)
        sheet.addView(Ui.wideButton(this, "Listo", Ui.PINK, Ui.DARK) {
            val km = field.text.toString().replace(',', '.').toDoubleOrNull()
            if (km == null || km < 0.1 || km > 300) { field.error = "Entre 0,1 y 300 km"; return@wideButton }
            store.sp.edit().putInt(LAST_GOAL, Math.round(km * 100).toInt() * 10).apply()
            dialog.dismiss()
        }, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(16) })
    }.setOnDismissListener { paint() }

    private fun start(kind: RunKind, goal: Int) {
        val wanted = mutableListOf<String>()
        if (!TrackService.canStart(this)) { wanted += Manifest.permission.ACCESS_FINE_LOCATION; wanted += Manifest.permission.ACCESS_COARSE_LOCATION }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !store.sp.getBoolean(ASKED_NOTES, false)) wanted += Manifest.permission.POST_NOTIFICATIONS
        if (wanted.isNotEmpty()) {
            store.sp.edit().putBoolean(ASKED_NOTES, true).apply()
            requestPermissions(wanted.toTypedArray(), REQ_START)
            return
        }
        if (getSystemService(LocationManager::class.java)?.isProviderEnabled(LocationManager.GPS_PROVIDER) == false) {
            toast("Prendé la ubicación para registrar el recorrido.")
            try { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } catch (_: Exception) { }
            return
        }
        Tracker.start(this, kind, goal)
        openRun()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_START || permissions.isEmpty()) return
        if (!TrackService.canStart(this)) { toast("Para medir la distancia hace falta la ubicación precisa."); return }
        // El aviso es opcional: sin él, la salida se registra igual.
        start(RunKind.entries.firstOrNull { it.name == store.sp.getString(LAST_KIND, null) } ?: RunKind.CORRER, store.sp.getInt(LAST_GOAL, 0))
    }

    private fun openRun() = startActivity(Intent(this, RunActivity::class.java))

    // --- Gimnasio ---

    private fun openRoutine(routine: Routine) = Ui.sheet(this, routine.name, 0.8f, dim = true) { dialog, sheet ->
        routine.exercises.forEach { e ->
            sheet.addView(Ui.text(this, e.name, 16f, bold = true).apply { setPadding(0, dp(8), 0, 0) })
            sheet.addView(Ui.text(this, e.summary(), 14f, Ui.MUTED))
        }
        fun option(label: String, color: Int, textColor: Int, action: () -> Unit) = sheet.addView(Ui.wideButton(this, label, color, textColor) { dialog.dismiss(); action() },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(12) })
        option("Empezar", Ui.PINK, Ui.DARK) {
            GymNow(routine).save(this)
            startActivity(Intent(this, GymActivity::class.java))
        }
        option("Editar", Ui.FIELD, Color.WHITE) { RoutineSheet.edit(this, routine, ::paint) }
    }

    companion object {
        private const val LAST_KIND = "ultimo_tipo"
        private const val LAST_GOAL = "ultima_meta"
        private const val ASKED_NOTES = "aviso_pedido"
        private const val REQ_START = 11
        private const val SHORT = 6
        fun count(n: Int, name: String) = "$n $name" + if (n == 1) "" else "s"
    }
}

/** Crear o cambiar una rutina. */
object RoutineSheet {
    fun edit(activity: Activity, old: Routine?, done: () -> Unit) {
        val exercises = old?.exercises.orEmpty().toMutableList()
        fun dp(value: Int) = Ui.dp(activity, value)
        fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }
        Ui.sheet(activity, if (old == null) "Nueva rutina" else "Editar rutina", 0.85f, dim = true) { dialog, box ->
            val name = Ui.field(activity, "Nombre (ej. Piernas)").apply { setText(old?.name.orEmpty()) }
            box.addView(name)
            val rows = MiniUi.column(activity)
            fun paint() {
                rows.removeAllViews()
                exercises.forEachIndexed { i, e ->
                    rows.addView(MiniUi.column(activity).apply {
                        background = Ui.pressable(Ui.FIELD, dp(14).toFloat())
                        setPadding(dp(14), dp(10), dp(14), dp(10))
                        addView(Ui.text(activity, e.name, 16f, bold = true))
                        addView(Ui.text(activity, e.summary(), 13f, Ui.MUTED))
                        setOnClickListener {
                            exercise(activity, e, i, exercises.size) { new, move ->
                                when {
                                    new == null -> exercises.removeAt(i)
                                    move != 0 -> { exercises.removeAt(i); exercises.add(i + move, new) }
                                    else -> exercises[i] = new
                                }
                                paint()
                            }
                        }
                    }, gap(8))
                }
            }
            paint()
            box.addView(rows, gap(6))
            box.addView(Ui.wideButton(activity, "Agregar ejercicio", Ui.FIELD, Color.WHITE) {
                exercise(activity, null, 0, 0) { new, _ -> new?.let { exercises += it }; paint() }
            }, gap(10))
            box.addView(Ui.wideButton(activity, "Guardar rutina", Ui.PINK, Ui.DARK) {
                val text = name.text.toString().trim().take(40)
                if (text.isEmpty()) { name.error = "Ponele un nombre"; return@wideButton }
                if (exercises.isEmpty()) { Toast.makeText(activity, "Agregá al menos un ejercicio.", Toast.LENGTH_SHORT).show(); return@wideButton }
                Workouts(activity).put(Routine(old?.id ?: System.currentTimeMillis(), text, exercises.toList()))
                dialog.dismiss()
                done()
            }, gap(18))
            if (old != null) box.addView(Ui.wideButton(activity, "Borrar rutina", Ui.FIELD, Ui.PINK) { Workouts(activity).removeRoutine(old.id); dialog.dismiss(); done() }, gap(10))
        }
    }

    /** [done] recibe el ejercicio (null si se borró) y cuánto moverlo en la lista. */
    private fun exercise(activity: Activity, old: Exercise?, at: Int, size: Int, done: (Exercise?, Int) -> Unit) {
        var now = old ?: Exercise("")
        fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, top) }
        Ui.sheet(activity, if (old == null) "Nuevo ejercicio" else "Ejercicio", 0.85f, dim = true) { dialog, box ->
            val name = Ui.field(activity, "Nombre (ej. Sentadillas)").apply { setText(now.name) }
            box.addView(name)
            box.addView(stepper(activity, "Series", { "${now.sets}" }) { now = now.copy(sets = (now.sets + it).coerceIn(1, 20)) }, gap(12))
            box.addView(stepper(activity, "Repeticiones", { "${now.reps}" }) { now = now.copy(reps = (now.reps + it).coerceIn(1, 100)) }, gap(4))
            box.addView(stepper(activity, "Peso", { if (now.kg > 0) "${Fmt.kg(now.kg)} kg" else "sin peso" }) { now = now.copy(kg = (now.kg + it * 2.5f).coerceIn(0f, 999f)) }, gap(4))
            box.addView(stepper(activity, "Descanso", { Fmt.time(now.rest) }) { now = now.copy(rest = (now.rest + it * 15).coerceIn(0, 600)) }, gap(4))
            fun save(move: Int) {
                val text = name.text.toString().trim().take(40)
                if (text.isEmpty()) { name.error = "Ponele un nombre"; return }
                dialog.dismiss()
                done(now.copy(name = text), move)
            }
            box.addView(Ui.wideButton(activity, "Listo", Ui.PINK, Ui.DARK) { save(0) }, gap(16))
            if (old == null) return@sheet
            fun option(label: String, color: Int = Color.WHITE, action: () -> Unit) = box.addView(Ui.wideButton(activity, label, Ui.FIELD, color, action), gap(10))
            if (at > 0) option("Subir") { save(-1) }
            if (at < size - 1) option("Bajar") { save(1) }
            option("Quitar de la rutina", Ui.PINK) { dialog.dismiss(); done(null, 0) }
        }
    }

    /** Nombre, menos, valor y más. */
    fun stepper(activity: Activity, name: String, value: () -> String, step: (Int) -> Unit): LinearLayout = MiniUi.row(activity).apply {
        val shown = MiniUi.title(activity, value(), 24f).apply { gravity = Gravity.CENTER }
        fun key(sign: String, by: Int) = Ui.text(activity, sign, 24f, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = (if (by > 0) "Más " else "Menos ") + name.lowercase()
            background = Ui.pressable(Ui.FIELD, Ui.dp(activity, 24).toFloat())
            setOnClickListener { step(by); shown.text = value() }
        }
        addView(Ui.text(activity, name, 16f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        addView(key("−", -1), LinearLayout.LayoutParams(Ui.dp(activity, 48), Ui.dp(activity, 48)))
        addView(shown, LinearLayout.LayoutParams(Ui.dp(activity, 92), Ui.WRAP))
        addView(key("+", 1), LinearLayout.LayoutParams(Ui.dp(activity, 48), Ui.dp(activity, 48)))
    }
}
