package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** La rutina en curso, con cada serie anotada. Se guarda en cada paso, así se puede seguir si la app se cierra. */
class GymNow(var routine: Routine, val start: Long = System.currentTimeMillis()) {
    var exercise = 0
    /** Las series hechas de cada ejercicio, en el orden de la rutina. */
    val logs = MutableList(routine.exercises.size) { listOf<SetDone>() }
    /** Cuándo termina el descanso; 0 si no se está descansando. */
    var restEnd = 0L
    var restFull = 0

    val now get() = routine.exercises[exercise]
    val done get() = logs.sumOf { it.size }
    fun full(i: Int) = logs[i].size >= routine.exercises[i].sets
    /** El que sigue sin terminar, desde el actual y dando la vuelta. */
    fun next(): Int? = (1..logs.size).map { (exercise + it) % logs.size }.firstOrNull { !full(it) }

    fun change(new: Exercise) { routine = routine.copy(exercises = routine.exercises.toMutableList().also { it[exercise] = new }) }
    fun log() = routine.exercises.zip(logs).filter { it.second.isNotEmpty() }.map { (e, sets) -> ExerciseLog(e.name, e.works, sets) }

    fun save(context: Context) = Workouts(context).sp.edit().putString(Workouts.GYM_NOW, JSONObject().put("r", routine.toJson()).put("i", start)
        .put("e", exercise).put("d", restEnd).put("f", restFull)
        .put("l", JSONArray(logs.map { ExerciseLog("", null, it).toJson() })).toString()).apply()

    companion object {
        fun load(context: Context): GymNow? = try {
            Workouts(context).sp.getString(Workouts.GYM_NOW, null)?.let { text ->
                val o = JSONObject(text)
                GymNow(Routine.fromJson(o.getJSONObject("r")), o.getLong("i")).apply {
                    exercise = o.getInt("e").coerceIn(routine.exercises.indices)
                    restEnd = o.getLong("d")
                    restFull = o.optInt("f")
                    o.optJSONArray("l")?.let { a -> for (i in logs.indices) if (i < a.length()) logs[i] = ExerciseLog.fromJson(a.getJSONObject(i)).sets }
                }
            }
        } catch (_: JSONException) { null } catch (_: IllegalArgumentException) { null }

        fun clear(context: Context) = Workouts(context).sp.edit().remove(Workouts.GYM_NOW).apply()

        /** Empieza [routine]. Si hay otra a medias, pregunta antes de perderla. */
        fun begin(activity: Activity, routine: Routine) {
            fun go() {
                GymNow(routine).save(activity)
                activity.startActivity(Intent(activity, GymActivity::class.java))
            }
            val open = load(activity)
            if (open == null || open.done == 0) { go(); return }
            Ui.sheet(activity, "Hay una rutina a medias", 0.6f, dim = true) { dialog, box ->
                box.addView(Ui.text(activity, "${open.routine.name}, ${TrainActivity.count(open.done, "serie")}", 15f, Ui.MUTED))
                box.addView(Ui.wideButton(activity, "Seguir con esa", Ui.PINK, Ui.DARK) { dialog.dismiss(); activity.startActivity(Intent(activity, GymActivity::class.java)) }, MiniUi.below(activity, 14))
                box.addView(Ui.wideButton(activity, "Descartarla y empezar la nueva", Ui.FIELD, Ui.PINK) { dialog.dismiss(); go() }, MiniUi.below(activity, 10))
            }
        }
    }
}

/** Hacer una rutina: el ejercicio actual con sus series, lo de la última vez y el descanso contado. La pantalla queda prendida mientras tanto. */
class GymActivity : Activity() {
    private lateinit var box: LinearLayout
    private lateinit var foot: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var gym: GymNow
    private lateinit var coach: Coach
    private val handler = Handler(Looper.getMainLooper())
    private var clock: TextView? = null
    private var bar: View? = null
    private var total: TextView? = null
    private var over = false
    private val kcalWeight by lazy { Player(this).kg }
    /** Lo que se va a anotar en la serie que sigue. */
    private var reps = 0
    private var kg = 0f

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gym = GymNow.load(this) ?: run { finish(); return }
        coach = Workouts(this).coach()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        box = MiniUi.column(this)
        foot = MiniUi.column(this)
        scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; addView(box) }
        val root = MiniUi.column(this).apply {
            setBackgroundColor(MiniUi.NAVY)
            addView(scroll, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
            addView(foot)
        }
        MiniUi.edges(this, root) { top, bottom ->
            box.setPadding(dp(20), dp(16) + top, dp(20), dp(12))
            foot.setPadding(dp(20), dp(10), dp(20), dp(16) + bottom)
        }
        setContentView(root)
        prepare()
        paint()
    }

    /** Propone peso y repeticiones: lo de la serie anterior de hoy o, al empezar, lo que dice [Coach.tip]. */
    private fun prepare() {
        val before = gym.logs[gym.exercise].lastOrNull()
        val tip = coach.tip(gym.now)
        reps = before?.reps ?: tip.reps
        kg = before?.kg ?: tip.kg
    }

    private fun go(i: Int) { gym.exercise = i; prepare(); gym.save(this); paint(); scroll.scrollTo(0, 0) }

    private fun paint() {
        val e = gym.now
        val sets = gym.logs[gym.exercise]
        box.removeAllViews()
        box.addView(MiniUi.row(this).apply {
            addView(MiniUi.label(context, gym.routine.name).apply { maxLines = 1 }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            total = MiniUi.title(context, "", 25f, MiniUi.SUB)
            addView(total)
        })
        // Un casillero por ejercicio: se puede saltar a cualquiera.
        box.addView(LinearLayout(this).apply {
            gym.routine.exercises.forEachIndexed { i, other ->
                val here = i == gym.exercise
                addView(Ui.text(context, if (gym.full(i)) "✓" else "${i + 1}", 15f, if (here) MiniUi.NAVY else if (gym.full(i)) MiniUi.PINK else Color.WHITE, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = Ui.pressable(if (here) MiniUi.PINK else MiniUi.FIELD, 0f)
                    contentDescription = "Ejercicio ${i + 1}: ${other.name}" + if (gym.full(i)) ", hecho" else ""
                    isFocusable = true
                    setOnClickListener { if (!here) go(i) }
                }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { if (i > 0) marginStart = dp(if (gym.logs.size > 8) 3 else 6) })
            }
        }, MiniUi.below(this, 12))

        box.addView(FigureView(this, e.name, moves = true, back = MiniUi.NAVY), MiniUi.below(this, 12, dp(150)))
        box.addView(MiniUi.title(this, Moves.titled(e.name, e.works), 34f), MiniUi.below(this, 10))
        box.addView(MiniUi.row(this).apply {
            val works = listOfNotNull(e.works?.title) + e.move?.also.orEmpty().map { it.title }
            addView(Ui.text(context, works.joinToString(" · ").ifEmpty { "Sin grupo muscular" } + "\n≈\u00a0${Kcal.exercise(e, kcalWeight)}\u00a0kcal con los descansos", 14f, MiniUi.SUB), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.icon(context, R.drawable.l_info, "Historial y cómo se hace") { GymSheets.about(this@GymActivity, e.name, coach) })
            addView(MiniUi.icon(context, R.drawable.l_repeat, "Cambiar ejercicio", action = ::swap).apply { if (sets.isNotEmpty()) visibility = View.GONE })
        })
        coach.tip(e).text?.let { box.addView(Ui.text(this, it, 15f, MiniUi.ORANGE, bold = true), MiniUi.below(this, 4)) }

        val last = coach.last(e.name)?.sets.orEmpty()
        for (i in 0 until maxOf(e.sets, sets.size)) box.addView(setRow(i, sets.getOrNull(i), last.getOrNull(i)), MiniUi.below(this, if (i == 0) 12 else 6))

        if (!gym.full(gym.exercise)) {
            box.addView(GymSheets.stepper(this, if (e.timed) "Segundos" else "Repeticiones", { "$reps" }, { typeReps { reps = it; paint() } }) { reps = (reps + it * if (e.timed) 5 else 1).coerceIn(1, Exercise.MAX_REPS); paintNext() }, MiniUi.below(this, 18))
            box.addView(GymSheets.stepper(this, "Peso", { if (kg > 0) "${Fmt.kg(kg)} kg" else "sin peso" }, { typeKg { kg = it; paint() } }) { kg = (kg + it * 2.5f).coerceIn(0f, 999f); paintNext() }, MiniUi.below(this, 6))
        }
        box.addView(LinearLayout(this).apply {
            addView(MiniUi.button(context, "Otra serie", main = false) { gym.change(gym.now.copy(sets = (maxOf(e.sets, sets.size) + 1).coerceAtMost(20))); gym.save(this@GymActivity); paint() }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.button(context, "Terminar", main = false, ::askFinish), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        }, MiniUi.below(this, 20))
        paintFoot()
    }

    private var nextLabel: TextView? = null
    private fun paintNext() { nextLabel?.text = SetDone(reps, kg).label(gym.now.timed) }

    /** Una serie: número, lo de la última vez y lo de hoy. Tocar una hecha la corrige. */
    private fun setRow(i: Int, done: SetDone?, before: SetDone?) = MiniUi.row(this).apply {
        val e = gym.now
        val current = i == gym.logs[gym.exercise].size
        minimumHeight = dp(48)
        setPadding(dp(14), 0, dp(14), 0)
        background = Ui.pressable(if (current) MiniUi.FIELD else MiniUi.NAVY, 0f)
        addView(MiniUi.title(context, "${i + 1}", 22f, if (done != null || current) Color.WHITE else MiniUi.LILAC), LinearLayout.LayoutParams(dp(30), Ui.WRAP))
        addView(Ui.text(context, before?.let { "antes ${it.label(e.timed)}" } ?: "", 14f, MiniUi.SUB), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        val value = MiniUi.title(context, (done ?: if (current) SetDone(reps, kg) else null)?.label(e.timed) ?: e.range, 24f, if (done != null) MiniUi.PINK else if (current) Color.WHITE else MiniUi.LILAC)
        if (current) nextLabel = value
        addView(value)
        if (done == null) return@apply
        val record = coach.best(e.name)?.let { old -> done.power > old.power && gym.logs[gym.exercise].take(i).none { it.power >= done.power } } == true
        addView(Ui.text(context, if (record) "  récord" else "  ✓", 14f, if (record) MiniUi.ORANGE else MiniUi.PINK, bold = true))
        contentDescription = "Serie ${i + 1}: ${done.label(e.timed)}. Tocá para corregir"
        setOnClickListener { fix(i, done) }
    }

    private fun typeReps(done: (Int) -> Unit) = GymSheets.number(this, if (gym.now.timed) "Segundos" else "Repeticiones", reps.toFloat(), 1f..Exercise.MAX_REPS.toFloat(), decimals = false) { done(it.toInt()) }
    private fun typeKg(done: (Float) -> Unit) = GymSheets.number(this, "Peso en kg", kg, 0f..999f, decimals = true, done = done)

    private fun fix(i: Int, old: SetDone) {
        var now = old
        val at = gym.exercise
        val timed = gym.now.timed
        Ui.sheet(this, "Serie ${i + 1}", 0.7f, dim = true) { dialog, sheet ->
            sheet.addView(GymSheets.stepper(this, if (timed) "Segundos" else "Repeticiones", { "${now.reps}" }) { now = now.copy(reps = (now.reps + it * if (timed) 5 else 1).coerceIn(1, Exercise.MAX_REPS)) })
            sheet.addView(GymSheets.stepper(this, "Peso", { if (now.kg > 0) "${Fmt.kg(now.kg)} kg" else "sin peso" }) { now = now.copy(kg = (now.kg + it * 2.5f).coerceIn(0f, 999f)) }, MiniUi.below(this, 6))
            fun put(sets: List<SetDone>) { gym.logs[at] = sets; gym.save(this); dialog.dismiss(); prepare(); paint() }
            sheet.addView(Ui.wideButton(this, "Listo", Ui.PINK, Ui.DARK) { put(gym.logs[at].mapIndexed { k, s -> if (k == i) now else s }) }, MiniUi.below(this, 16))
            sheet.addView(Ui.wideButton(this, "Borrar esta serie", Ui.FIELD, Ui.PINK) { put(gym.logs[at].filterIndexed { k, _ -> k != i }) }, MiniUi.below(this, 10))
        }
    }

    /** El pie: anotar la serie, el descanso o pasar a lo que sigue. */
    private fun paintFoot() {
        foot.removeAllViews()
        clock = null
        bar = null
        val next = gym.next()
        if (gym.restEnd > System.currentTimeMillis()) {
            foot.addView(FrameLayout(this).apply {
                setBackgroundColor(MiniUi.FIELD)
                bar = View(context).apply { setBackgroundColor(MiniUi.ORANGE); pivotX = 0f }
                addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            }, LinearLayout.LayoutParams(Ui.MATCH, dp(8)))
            foot.addView(MiniUi.row(this).apply {
                clock = MiniUi.title(context, "", 62f)
                addView(MiniUi.column(context).apply { addView(MiniUi.label(context, "Descanso")); addView(clock) }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(MiniUi.button(context, "+15\u00a0s", main = false) { gym.restEnd += 15_000; gym.restFull += 15; gym.save(this@GymActivity); refresh() }, LinearLayout.LayoutParams(dp(76), Ui.WRAP))
                addView(MiniUi.button(context, "Seguir", main = true) { gym.restEnd = 0; gym.save(this@GymActivity); paintFoot() }, LinearLayout.LayoutParams(dp(104), Ui.WRAP).apply { marginStart = dp(10) })
            }, MiniUi.below(this, 10))
        } else if (!gym.full(gym.exercise)) {
            foot.addView(MiniUi.button(this, "Serie hecha", main = true, ::setDone), LinearLayout.LayoutParams(Ui.MATCH, dp(64)))
        } else if (next != null) {
            foot.addView(MiniUi.button(this, "Seguir con ${gym.routine.exercises[next].name}", main = true) { go(next) }, LinearLayout.LayoutParams(Ui.MATCH, dp(64)))
        } else foot.addView(MiniUi.button(this, "Terminar y guardar", main = true, ::finishGym), LinearLayout.LayoutParams(Ui.MATCH, dp(64)))
        refresh()
    }

    private fun setDone() {
        val e = gym.now
        gym.logs[gym.exercise] = gym.logs[gym.exercise] + SetDone(reps, kg)
        val next = gym.next()
        val full = gym.full(gym.exercise)
        // Después de la última serie de todas no hay nada que esperar.
        if (!full || next != null) { gym.restEnd = System.currentTimeMillis() + e.rest * 1000L; gym.restFull = e.rest }
        if (full && next != null) go(next) else { gym.save(this); paint() }
    }

    private fun swap() {
        val sp = Workouts(this).sp
        val gear = Gear.entries.firstOrNull { it.name == sp.getString(GymSheets.GEAR, null) } ?: Gear.GIMNASIO
        val goal = Goal.entries.firstOrNull { it.name == sp.getString(GymSheets.GOAL, null) } ?: Goal.MUSCULO
        val new = coach.swap(gym.now, gear, goal, gym.routine.exercises.map { it.name })
        if (new != null) { gym.change(new); go(gym.exercise) }
        else GymSheets.pick(this, gym.now.works) { gym.change(goal.dose(it)); go(gym.exercise) }
    }

    private fun refresh() {
        if (over) return
        total?.show("${((System.currentTimeMillis() - gym.start) / 60_000).coerceAtLeast(0)} min")
        val clock = clock ?: return
        val left = gym.restEnd - System.currentTimeMillis()
        if (left <= 0) {
            gym.restEnd = 0
            gym.save(this)
            try { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1)) } catch (_: RuntimeException) { }
            paintFoot()
            return
        }
        val seconds = ((left + 999) / 1000).toInt()
        clock.show(Fmt.time(seconds))
        bar?.scaleX = (seconds.toFloat() / gym.restFull.coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    private val tick = object : Runnable {
        override fun run() { refresh(); if (!over) handler.postDelayed(this, 200) }
    }

    private fun askFinish() = Ui.sheet(this, "¿Terminás la rutina?", 0.6f, dim = true) { dialog, sheet ->
        fun option(label: String, color: Int, textColor: Int, action: () -> Unit) = sheet.addView(Ui.wideButton(this, label, color, textColor) { dialog.dismiss(); action() },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(10) })
        if (gym.done > 0) option("Terminar y guardar", Ui.PINK, Ui.DARK, ::finishGym)
        option("Seguir entrenando", Ui.FIELD, Color.WHITE) { }
        option("Descartar, no la guardes", Ui.FIELD, Ui.PINK) { GymNow.clear(this); finish() }
    }

    private fun finishGym() {
        over = true
        val store = Workouts(this)
        val logs = gym.log()
        val volume = logs.sumOf { log -> if (log.timed) 0.0 else log.sets.sumOf { (it.kg * it.reps).toDouble() } }.toInt()
        val session = GymSession(gym.start, gym.routine.name, ((System.currentTimeMillis() - gym.start) / 1000).toInt(), gym.done, volume, logs, gym.routine.id)
        store.add(session)
        // La rutina guardada recuerda el último peso de cada ejercicio.
        store.routines().firstOrNull { it.id == gym.routine.id }?.let { kept ->
            store.put(kept.copy(exercises = kept.exercises.map { e -> logs.firstOrNull { it.name == e.name }?.let { log -> e.copy(kg = log.sets.maxOf { it.kg }) } ?: e }))
        }
        GymNow.clear(this)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        box.removeAllViews()
        foot.removeAllViews()
        box.addView(MiniUi.label(this, session.name))
        box.addView(MiniUi.title(this, "MISIÓN CUMPLIDA", 46f))
        box.addView(LinearLayout(this).apply {
            addView(MiniUi.stat(context, "${session.sets}", "series", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.stat(context, Fmt.time(session.seconds), "tiempo", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            if (session.volume > 0) addView(MiniUi.stat(context, "${session.volume}", "kg movidos", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.stat(context, "≈\u00a0${Kcal.gym(session, kcalWeight)}", "kcal", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }, MiniUi.below(this, 18))
        box.addView(MiniUi.pay(this, Player(this).ofGym(session.id), "El gimnasio da respeto desde 15 minutos."), MiniUi.below(this, 16))
        val worked = Coach.sets(listOf(session))
        box.addView(BodyView(this, worked, goal = 4), MiniUi.below(this, 20, dp(260)))
        val records = logs.mapNotNull { log ->
            val old = coach.best(log.name) ?: return@mapNotNull null
            log.sets.maxByOrNull { it.power }?.takeIf { it.power > old.power }?.let { log.name to it.label(log.timed) }
        }
        if (records.isNotEmpty()) {
            box.addView(MiniUi.label(this, "Récords", MiniUi.ORANGE), MiniUi.below(this, 20))
            records.forEach { (name, value) ->
                box.addView(MiniUi.row(this).apply {
                    addView(Ui.text(context, name, 16f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                    addView(MiniUi.title(context, value, 24f))
                }, MiniUi.below(this, 8))
            }
        }
        scroll.scrollTo(0, 0)
        foot.addView(MiniUi.button(this, "Listo", main = true) { finish() })
    }

    override fun onStart() { super.onStart(); if (::gym.isInitialized) handler.post(tick) }
    override fun onStop() { handler.removeCallbacks(tick); super.onStop() }
}
