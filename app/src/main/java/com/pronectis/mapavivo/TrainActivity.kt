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
    private var tab = 0

    private fun dp(value: Int) = Ui.dp(this, value)
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Workouts(this)
        tab = store.sp.getInt(TAB, 0).coerceIn(0, 2)
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(MiniUi.NAVY); addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(16) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
    }

    override fun onResume() { super.onResume(); paint() }

    private fun paint() {
        box.removeAllViews()
        box.addView(MiniUi.title(this, "ENTRENAR", 40f))
        box.addView(MiniUi.tabs(this, listOf("Salidas", "Gimnasio", "Historial"), tab) { tab = it; store.sp.edit().putInt(TAB, it).apply(); paint() }, MiniUi.below(this, 14))
        when (tab) { 0 -> paintOut(); 1 -> paintGym(); else -> paintHistory() }
    }

    private fun paintOut() {
        box.addView(MiniUi.week(this, store.week()), MiniUi.below(this, 20))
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
    }

    private fun paintGym() {
        val now = GymNow.load(this)
        if (now != null) box.addView(MiniUi.item(this, R.drawable.l_dumbbell, "Seguir con ${now.routine.name}", if (now.done == 1) "1 serie hecha" else "${now.done} series hechas", main = true) {
            startActivity(Intent(this, GymActivity::class.java))
        }, MiniUi.below(this, 18))
        box.addView(LinearLayout(this).apply {
            addView(MiniUi.button(context, "Sugerirme uno", main = now == null) { GymSheets.suggest(this@TrainActivity, ::paint) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.button(context, "Armar mi semana", main = false) { GymSheets.plans(this@TrainActivity, ::paint) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        }, MiniUi.below(this, 18))

        // Los músculos de esta semana: el dibujo, y al lado lo que más falta.
        val sets = store.coach().week(Workouts.monday())
        box.addView(MiniUi.label(this, "Músculos esta semana"), MiniUi.below(this, 28))
        box.addView(MiniUi.row(this).apply {
            background = Ui.pressable(MiniUi.NAVY, 0f)
            isFocusable = true
            contentDescription = "Ver series por músculo"
            addView(BodyView(context, sets), LinearLayout.LayoutParams(0, dp(210), 1.25f))
            addView(MiniUi.column(context).apply {
                addView(Ui.text(context, if (sets.isEmpty()) "Se pinta con las series que anotes" else "Lo que más falta", 13f, MiniUi.SUB))
                if (sets.isNotEmpty()) Muscle.entries.sortedWith(compareBy({ sets[it] ?: 0f }, { !it.big })).take(4).forEach { addView(muscleRow(it, sets[it] ?: 0f), MiniUi.below(context, 10)) }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
            setOnClickListener { muscles(sets) }
        }, MiniUi.below(this, 10))

        val routines = store.routines()
        val sessions = store.sessions()
        fun last(routine: Routine) = sessions.firstOrNull { it.routine == routine.id || (it.routine == null && it.name == routine.name) }
        // Con varias rutinas, la que toca es la que hace más que no se hace.
        val turn = if (routines.size > 1) routines.minByOrNull { last(it)?.id ?: 0 } else null
        box.addView(MiniUi.label(this, "Mis rutinas"), MiniUi.below(this, 28))
        routines.forEach { routine ->
            val detail = (if (routine == turn) "Te toca · " else "") + (last(routine)?.let { day(it.id) } ?: "Sin hacer") + " · " + count(routine.exercises.size, "ejercicio")
            box.addView(MiniUi.item(this, R.drawable.l_dumbbell, routine.name, detail, main = routine == turn && now == null) { openRoutine(routine) }, MiniUi.below(this, 10))
        }
        box.addView(LinearLayout(this).apply {
            addView(MiniUi.button(context, "Nueva rutina", main = false) { GymSheets.edit(this@TrainActivity, null, ::paint) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.button(context, "Ejercicios", main = false) { GymSheets.pick(this@TrainActivity, null, "Ejercicios", custom = false) { GymSheets.about(this@TrainActivity, it.name, store.coach()) } },
                LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        }, MiniUi.below(this, 10))
    }

    private fun muscleRow(muscle: Muscle, sets: Float) = MiniUi.column(this).apply {
        addView(MiniUi.row(context).apply {
            addView(Ui.text(context, muscle.title, 14f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(Ui.text(context, Fmt.kg(sets), 14f, if (sets >= Muscle.GOAL) MiniUi.PINK else MiniUi.SUB, bold = true))
        })
        addView(android.widget.FrameLayout(context).apply {
            setBackgroundColor(0xFF3A3F6E.toInt())
            addView(android.view.View(context).apply { setBackgroundColor(MiniUi.PINK); pivotX = 0f; scaleX = (sets / Muscle.GOAL).coerceIn(0f, 1f) }, android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }, MiniUi.below(context, 4, dp(6)))
    }

    private fun muscles(sets: Map<Muscle, Float>) = Ui.sheet(this, "Series de esta semana", 0.85f, dim = true) { _, sheet ->
        sheet.addView(Ui.text(this, "Para ganar músculo se recomiendan unas ${Muscle.GOAL} por grupo. El que solo ayuda suma media.", 14f, Ui.MUTED))
        Muscle.entries.sortedByDescending { sets[it] ?: 0f }.forEach { sheet.addView(muscleRow(it, sets[it] ?: 0f), MiniUi.below(this, 12)) }
    }

    private fun paintHistory() {
        box.addView(MiniUi.week(this, store.week()), MiniUi.below(this, 20))
        val done = (store.runs().map { it.id to { runRow(it) } } + store.sessions().map { it.id to { gymRow(it) } }).sortedByDescending { it.first }
        box.addView(MiniUi.label(this, "Lo que hiciste"), MiniUi.below(this, 28))
        if (done.isEmpty()) box.addView(Ui.text(this, "Acá van a quedar tus salidas y entrenamientos.", 15f, MiniUi.SUB), MiniUi.below(this, 10))
        done.take(if (allHistory) done.size else SHORT).forEach { (_, row) -> box.addView(row(), MiniUi.below(this, 10)) }
        if (!allHistory && done.size > SHORT) box.addView(MiniUi.button(this, "Ver todo (${done.size})", main = false) { allHistory = true; paint() }, MiniUi.below(this, 10))
    }

    private fun runRow(run: Run) = MiniUi.item(this, run.kind.glyph, "${run.kind.title} ${Fmt.km(run.meters.toDouble())} km",
        "${day(run.id)} · ${Fmt.time(run.seconds)} · ${Fmt.pace(run.seconds.toDouble(), run.meters.toDouble())} min/km") {
        startActivity(Intent(this, RunActivity::class.java).putExtra(RunActivity.EXTRA_ID, run.id))
    }

    private fun gymRow(session: GymSession) = MiniUi.item(this, R.drawable.l_dumbbell, session.name,
        listOfNotNull(day(session.id), Fmt.time(session.seconds), "${session.sets} series", if (session.volume > 0) "${session.volume} kg movidos" else null).joinToString(" · ")) {
        Ui.sheet(this, session.name, 0.85f, dim = true) { dialog, sheet ->
            session.logs.forEach { log ->
                sheet.addView(Ui.text(this, log.name, 16f, bold = true).apply { setPadding(0, dp(8), 0, 0) })
                sheet.addView(Ui.text(this, log.label(), 14f, Ui.MUTED).apply { setPadding(0, 0, 0, dp(6)) })
            }
            Player(this).ofGym(session.id)?.let {
                sheet.addView(Ui.text(this, "Si la borrás, se descuentan los ${it.respect} de respeto que te dio.", 14f, Ui.MUTED).apply { setPadding(0, dp(10), 0, dp(14)) })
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
        sheet.addView(Ui.text(this, "Unos ${routine.minutes} minutos · " + routine.muscles.joinToString { it.title }, 14f, Ui.MUTED))
        routine.exercises.forEach { e ->
            sheet.addView(Ui.text(this, e.name, 16f, bold = true).apply { setPadding(0, dp(8), 0, 0) })
            sheet.addView(Ui.text(this, e.summary(), 14f, Ui.MUTED))
        }
        fun option(label: String, color: Int, textColor: Int, action: () -> Unit) = sheet.addView(Ui.wideButton(this, label, color, textColor) { dialog.dismiss(); action() },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(12) })
        option("Empezar", Ui.PINK, Ui.DARK) {
            GymNow.begin(this, routine)
        }
        option("Editar", Ui.FIELD, Color.WHITE) { GymSheets.edit(this, routine, ::paint) }
    }

    companion object {
        private const val LAST_KIND = "ultimo_tipo"
        private const val LAST_GOAL = "ultima_meta"
        private const val ASKED_NOTES = "aviso_pedido"
        private const val REQ_START = 11
        private const val TAB = "solapa"
        private const val SHORT = 10
        fun day(id: Long): String {
            val date = Instant.ofEpochMilli(id).atZone(ZoneId.systemDefault()).toLocalDate()
            return if (date == LocalDate.now()) "Hoy" else if (date == LocalDate.now().minusDays(1)) "Ayer"
                else date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale("es", "AR")))
        }

        fun count(n: Int, name: String) = "$n $name" + if (n == 1) "" else "s"
    }
}
