package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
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
import org.json.JSONException
import org.json.JSONObject

/** La rutina en curso. Se guarda en cada paso, así se puede seguir si la app se cierra. */
class GymNow(var routine: Routine, val start: Long = System.currentTimeMillis()) {
    var exercise = 0
    /** Series ya hechas del ejercicio actual. */
    var set = 0
    var done = 0
    var volume = 0f
    /** Cuándo termina el descanso; 0 si no se está descansando. */
    var restEnd = 0L

    val now get() = routine.exercises[exercise]

    fun save(context: Context) = Workouts(context).sp.edit().putString(Workouts.GYM_NOW, JSONObject().put("r", routine.toJson()).put("i", start)
        .put("e", exercise).put("s", set).put("h", done).put("v", volume.toDouble()).put("d", restEnd).toString()).apply()

    companion object {
        fun load(context: Context): GymNow? = try {
            Workouts(context).sp.getString(Workouts.GYM_NOW, null)?.let { text ->
                val o = JSONObject(text)
                GymNow(Routine.fromJson(o.getJSONObject("r")), o.getLong("i")).apply {
                    exercise = o.getInt("e").coerceIn(routine.exercises.indices)
                    set = o.getInt("s")
                    done = o.getInt("h")
                    volume = o.getDouble("v").toFloat()
                    restEnd = o.getLong("d")
                }
            }
        } catch (_: JSONException) { null } catch (_: IllegalArgumentException) { null }

        fun clear(context: Context) = Workouts(context).sp.edit().remove(Workouts.GYM_NOW).apply()
    }
}

/** Hacer una rutina: de a una serie, con el descanso contado. La pantalla queda prendida mientras tanto. */
class GymActivity : Activity() {
    private lateinit var box: LinearLayout
    private lateinit var gym: GymNow
    private val handler = Handler(Looper.getMainLooper())
    private var clock: TextView? = null
    private var bar: View? = null
    private var total: TextView? = null
    private var over = false

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gym = GymNow.load(this) ?: run { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(MiniUi.NAVY); isFillViewport = true; addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(16) + top, dp(20), dp(20) + bottom) }
        setContentView(scroll)
        paint()
    }

    private fun paint() {
        box.removeAllViews()
        clock = null
        bar = null
        box.addView(MiniUi.row(this).apply {
            addView(MiniUi.square(context, R.drawable.l_dumbbell, 44), LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(MiniUi.column(context).apply { addView(MiniUi.label(context, "Rutina en curso")); addView(MiniUi.title(context, gym.routine.name, 25f)) },
                LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
            total = MiniUi.title(context, "", 25f, MiniUi.SUB)
            addView(total)
        })
        val resting = gym.restEnd > System.currentTimeMillis()
        box.addView(View(this), LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        if (resting) paintRest() else paintSet()
        box.addView(View(this), LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        val next = gym.routine.exercises.getOrNull(gym.exercise + 1)
        if (next != null) box.addView(Ui.text(this, "Después: ${next.name}, ${next.summary()}", 14f, MiniUi.SUB), MiniUi.below(this, 20))
        box.addView(LinearLayout(this).apply {
            if (next != null) addView(MiniUi.button(context, "Pasar al siguiente", main = false) { advance(); paint() }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginEnd = dp(10) })
            addView(MiniUi.button(context, "Terminar", main = false, ::askFinish), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }, MiniUi.below(this, 14))
        refresh()
    }

    private fun paintSet() {
        val e = gym.now
        box.addView(MiniUi.label(this, "Serie ${gym.set + 1} de ${e.sets}"), MiniUi.below(this, 20))
        box.addView(MiniUi.title(this, e.name, 46f), MiniUi.below(this, 4))
        // Lo que se cambie acá queda en la rutina para la próxima vez.
        fun change(new: Exercise) {
            gym.routine = gym.routine.copy(exercises = gym.routine.exercises.toMutableList().also { it[gym.exercise] = new })
            gym.save(this)
            val store = Workouts(this)
            if (store.routines().any { it.id == gym.routine.id }) store.put(gym.routine)
        }
        box.addView(RoutineSheet.stepper(this, "Repeticiones", { "${gym.now.reps}" }) { change(gym.now.copy(reps = (gym.now.reps + it).coerceIn(1, 100))) }, MiniUi.below(this, 22))
        box.addView(RoutineSheet.stepper(this, "Peso", { if (gym.now.kg > 0) "${Fmt.kg(gym.now.kg)} kg" else "sin peso" }) {
            change(gym.now.copy(kg = (gym.now.kg + it * 2.5f).coerceIn(0f, 999f)))
        }, MiniUi.below(this, 6))
        box.addView(MiniUi.button(this, "Serie hecha", main = true, ::setDone), MiniUi.below(this, 26, dp(64)))
    }

    private fun paintRest() {
        box.addView(MiniUi.label(this, "Descanso"), MiniUi.below(this, 20))
        clock = MiniUi.title(this, "", 120f)
        box.addView(clock)
        box.addView(FrameLayout(this).apply {
            setBackgroundColor(MiniUi.FIELD)
            bar = View(context).apply { setBackgroundColor(MiniUi.ORANGE); pivotX = 0f }
            addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }, MiniUi.below(this, 14, dp(12)))
        box.addView(Ui.text(this, "Sigue ${gym.now.name}, serie ${gym.set + 1} de ${gym.now.sets}", 16f).apply { gravity = Gravity.START }, MiniUi.below(this, 12))
        box.addView(LinearLayout(this).apply {
            addView(MiniUi.button(context, "Seguir ahora", main = true) { gym.restEnd = 0; gym.save(this@GymActivity); paint() }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.button(context, "15 segundos más", main = false) { gym.restEnd += 15_000; gym.save(this@GymActivity); refresh() },
                LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        }, MiniUi.below(this, 22))
    }

    private fun setDone() {
        val e = gym.now
        gym.done++
        gym.set++
        gym.volume += e.kg * e.reps
        gym.restEnd = System.currentTimeMillis() + e.rest * 1000L
        if (gym.set >= e.sets) {
            if (gym.exercise == gym.routine.exercises.lastIndex) { finishGym(); return }
            val end = gym.restEnd
            advance()
            gym.restEnd = end
        }
        gym.save(this)
        paint()
    }

    private fun advance() {
        gym.exercise = (gym.exercise + 1).coerceAtMost(gym.routine.exercises.lastIndex)
        gym.set = 0
        gym.restEnd = 0
        gym.save(this)
    }

    private fun refresh() {
        if (over) return
        total?.show(Fmt.time(((System.currentTimeMillis() - gym.start) / 1000).toInt().coerceAtLeast(0)))
        val clock = clock ?: return
        val left = gym.restEnd - System.currentTimeMillis()
        if (left <= 0) {
            gym.restEnd = 0
            gym.save(this)
            try { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1)) } catch (_: RuntimeException) { }
            paint()
            return
        }
        val seconds = ((left + 999) / 1000).toInt()
        clock.show(Fmt.time(seconds))
        bar?.scaleX = (seconds.toFloat() / rested().coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    /** Cuánto dura este descanso: el del ejercicio recién hecho, que puede ser el anterior. */
    private fun rested() = (if (gym.set == 0) gym.routine.exercises.getOrNull(gym.exercise - 1) else gym.now)?.rest ?: gym.now.rest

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
        val session = GymSession(gym.start, gym.routine.name, ((System.currentTimeMillis() - gym.start) / 1000).toInt(), gym.done, gym.volume.toInt())
        store.add(session)
        GymNow.clear(this)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        box.removeAllViews()
        box.addView(View(this), LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        box.addView(MiniUi.label(this, session.name))
        box.addView(MiniUi.title(this, "MISIÓN CUMPLIDA", 46f))
        box.addView(LinearLayout(this).apply {
            addView(MiniUi.stat(context, "${session.sets}", "series"), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(MiniUi.stat(context, Fmt.time(session.seconds), "tiempo"), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            if (session.volume > 0) addView(MiniUi.stat(context, "${session.volume}", "kg movidos"))
        }, MiniUi.below(this, 18))
        box.addView(MiniUi.pay(this, Player(this).ofGym(session.id), "El gimnasio da respeto desde 15 minutos."), MiniUi.below(this, 16))
        box.addView(MiniUi.week(this, store.week()), MiniUi.below(this, 24))
        box.addView(View(this), LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        box.addView(MiniUi.button(this, "Listo", main = true) { finish() }, MiniUi.below(this, 20))
    }

    override fun onStart() { super.onStart(); if (::gym.isInitialized) handler.post(tick) }
    override fun onStop() { handler.removeCallbacks(tick); super.onStop() }
}
