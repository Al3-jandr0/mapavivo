package com.pronectis.mapavivo

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast

/** Los paneles del gimnasio: sugerir, armar la semana, elegir ejercicios y editar rutinas. */
object GymSheets {
    const val GOAL = "sugerir_meta"
    const val GEAR = "sugerir_equipo"

    private fun gap(activity: Activity, top: Int) = MiniUi.below(activity, top)
    private fun toast(activity: Activity, text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
    private fun note(activity: Activity, text: String) = Ui.iconText(activity, text, 13f, Ui.MUTED)

    /** Un dibujo y dos líneas, tocables si hay [action]. */
    private fun row(activity: Activity, picture: View, name: CharSequence, detail: String, action: (() -> Unit)?) = MiniUi.row(activity).apply {
        background = Ui.pressable(Ui.FIELD, Ui.dp(activity, 14).toFloat())
        setPadding(Ui.dp(activity, 8), Ui.dp(activity, 6), Ui.dp(activity, 12), Ui.dp(activity, 6))
        addView(picture, LinearLayout.LayoutParams(Ui.dp(activity, 60), Ui.dp(activity, 60)))
        addView(MiniUi.column(activity).apply {
            addView(Ui.text(activity, name, 15f, bold = true))
            addView(Ui.text(activity, detail, 13f, Ui.MUTED))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = Ui.dp(activity, 10) })
        if (action != null) { isFocusable = true; setOnClickListener { action() } }
    }

    /** Un ejercicio: su dibujo, el nombre con la parte del cuerpo y un detalle. */
    fun line(activity: Activity, name: String, muscle: Muscle?, detail: String, action: (() -> Unit)? = null) =
        row(activity, FigureView(activity, name, back = Ui.FIELD), Moves.titled(name, muscle), detail, action)

    /** El de una rutina, con lo que hay que hacer y las calorías. */
    fun line(activity: Activity, e: Exercise, kg: Float, action: () -> Unit) = line(activity, e.name, e.works, "${e.summary()} · ≈\u00a0${Kcal.exercise(e, kg)}\u00a0kcal", action)

    private fun icon(activity: Activity, glyph: Int) = ImageView(activity).apply {
        setImageResource(glyph)
        setColorFilter(MiniUi.SOFT_PINK)
        Ui.dp(activity, 18).let { setPadding(it, it, it, it) }
    }

    // --- Sugerir ---

    private class Wish(private val activity: Activity) {
        private val sp = Workouts(activity).sp
        var goal = Goal.entries.firstOrNull { it.name == sp.getString(GOAL, null) } ?: Goal.MUSCULO
        var gear = Gear.entries.firstOrNull { it.name == sp.getString(GEAR, null) } ?: Gear.GIMNASIO

        /** Las dos preguntas que se recuerdan. */
        fun ask(box: LinearLayout, changed: () -> Unit) {
            box.addView(note(activity, "Con qué"), gap(activity, 14))
            box.addView(Ui.chips(activity, Gear.entries.map { it.title }, gear.ordinal) { gear = Gear.entries[it]; sp.edit().putString(GEAR, gear.name).apply(); changed() }, gap(activity, 6))
            box.addView(note(activity, "Para qué"), gap(activity, 14))
            box.addView(Ui.chips(activity, Goal.entries.map { it.title }, goal.ordinal) { goal = Goal.entries[it]; sp.edit().putString(GOAL, goal.name).apply(); changed() }, gap(activity, 6))
        }
    }

    /** Un entrenamiento para hacer ahora o guardar. */
    fun suggest(activity: Activity, done: () -> Unit) = Ui.sheet(activity, "Entrenamiento sugerido", 0.88f, dim = true) { dialog, box ->
        val wish = Wish(activity)
        val store = Workouts(activity)
        val coach = store.coach()
        val kg = Player(activity).kg
        var focus = Focus.FALTA
        var variant = 0
        lateinit var routine: Routine
        val list = MiniUi.column(activity)
        fun show() {
            list.removeAllViews()
            list.addView(note(activity, "Unos ${routine.minutes} minutos, ≈\u00a0${Kcal.routine(routine, kg)}\u00a0kcal. Tocá un ejercicio para cambiarlo."))
            routine.exercises.forEachIndexed { i, e ->
                list.addView(line(activity, e, kg) {
                    coach.swap(e, wish.gear, wish.goal, routine.exercises.map { it.name })?.let { new -> routine = routine.copy(exercises = routine.exercises.toMutableList().also { it[i] = new }); show() }
                        ?: toast(activity, "No hay otro para ese músculo con este equipo.")
                }, gap(activity, 6))
            }
        }
        fun build() { routine = coach.build(focus, wish.goal, wish.gear, variant, Workouts.monday()); show() }
        box.addView(note(activity, "Qué trabajar"))
        box.addView(Ui.chips(activity, Focus.entries.map { it.title }, focus.ordinal) { focus = Focus.entries[it]; variant = 0; build() }, gap(activity, 6))
        wish.ask(box) { build() }
        box.addView(LinearLayout(activity).apply {
            fun add(label: String, color: Int, textColor: Int, weight: Float, action: () -> Unit) = addView(Ui.wideButton(activity, label, color, textColor, action),
                LinearLayout.LayoutParams(0, Ui.WRAP, weight).apply { if (childCount > 0) marginStart = Ui.dp(activity, 8) })
            add("Empezar", Ui.PINK, Ui.DARK, 1.3f) { dialog.dismiss(); GymNow.begin(activity, routine) }
            add("Guardar", Ui.FIELD, Color.WHITE, 1f) { store.put(routine.copy(id = System.currentTimeMillis())); dialog.dismiss(); toast(activity, "Guardada en Mis rutinas"); done() }
            add("Otro", Ui.FIELD, Color.WHITE, 0.8f) { variant++; build() }
        }, gap(activity, 18))
        box.addView(list, gap(activity, 16))
        build()
    }

    /** Una semana entera: crea las rutinas de una vez. */
    fun plans(activity: Activity, done: () -> Unit) = Ui.sheet(activity, "Armar mi semana", 0.88f, dim = true) { dialog, box ->
        val wish = Wish(activity)
        val store = Workouts(activity)
        box.addView(note(activity, "Los grupos grandes se trabajan al menos dos veces por semana."))
        wish.ask(box) { }
        box.addView(note(activity, "Cuántos días"), gap(activity, 14))
        Plan.entries.forEach { plan ->
            box.addView(row(activity, icon(activity, R.drawable.l_calendar_range), plan.title, plan.detail) {
                val coach = store.coach()
                val at = System.currentTimeMillis()
                plan.days.forEachIndexed { i, focus ->
                    val turn = plan.days.take(i).count { it == focus }
                    val name = focus.title + if (plan.days.count { it == focus } > 1) " ${'A' + turn}" else ""
                    store.put(coach.build(focus, wish.goal, wish.gear, turn, Workouts.monday(), name).copy(id = at + i))
                }
                dialog.dismiss()
                toast(activity, "${TrainActivity.count(plan.days.size, "rutina")} en Mis rutinas")
                done()
            }, gap(activity, 8))
        }
    }

    // --- Ejercicios ---

    /** Lista de ejercicios con buscador. [custom] permite sumar uno que no está. */
    fun pick(activity: Activity, muscle: Muscle?, title: String = "Elegir ejercicio", custom: Boolean = true, picked: (Move) -> Unit): Dialog = pickAny(activity, muscle, title, custom) { move, _, _ -> move?.let(picked) }

    private fun pickAny(activity: Activity, muscle: Muscle?, title: String, custom: Boolean, picked: (Move?, String, Muscle?) -> Unit) = Ui.sheet(activity, title, 0.88f, dim = true) { dialog, box ->
        var filter = muscle
        val search = Ui.field(activity, if (custom) "Buscar o escribir otro" else "Buscar")
        val list = MiniUi.column(activity)
        fun paint() {
            list.removeAllViews()
            val text = search.text.toString().trim().take(40)
            val key = Moves.key(text)
            val found = Moves.all.filter { (filter == null || it.muscle == filter) && Moves.key(it.name).contains(key) }
            if (custom && text.isNotEmpty() && Moves.of(text) == null)
                list.addView(row(activity, icon(activity, R.drawable.l_plus), "Agregar «$text»", filter?.let { "Cuenta para ${it.title}" } ?: "Elegí un músculo arriba para que cuente en la semana") { dialog.dismiss(); picked(null, text, filter) }, gap(activity, 8))
            found.forEach { list.addView(line(activity, it.name, it.muscle, "${it.muscle.title} · ${it.gear.title}") { dialog.dismiss(); picked(it, it.name, null) }, gap(activity, 8)) }
            if (list.childCount == 0) list.addView(note(activity, "No hay ninguno con ese nombre."), gap(activity, 12))
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = paint()
        })
        box.addView(search)
        box.addView(Ui.chips(activity, listOf("Todos") + Muscle.entries.map { it.title }, filter?.let { it.ordinal + 1 } ?: 0) { filter = Muscle.entries.getOrNull(it - 1); paint() }, gap(activity, 10))
        box.addView(list)
        paint()
    }

    /** Qué trabaja un ejercicio, el récord y las últimas veces. */
    fun about(activity: Activity, name: String, coach: Coach) = Ui.sheet(activity, name, 0.8f, dim = true, head = Ui.text(activity, Moves.titled(name, Moves.of(name)?.muscle), 20f, bold = true)) { _, box ->
        val move = Moves.of(name)
        if (move != null) box.addView(FigureView(activity, name, moves = true, back = Ui.SHEET), LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(activity, 210)))
        if (move != null) box.addView(Ui.text(activity, move.muscle.title + if (move.also.isEmpty()) "" else ". Ayudan: " + move.also.joinToString { it.title.lowercase() }, 15f, Ui.MUTED))
        val history = coach.history(name)
        coach.best(name)?.let { box.addView(Ui.text(activity, "Récord: ${it.label(history.first().second.timed)}" + if (it.kg > 0) " (kg × repeticiones)" else "", 16f, MiniUi.ORANGE, bold = true), gap(activity, 12)) }
        if (history.size > 1) {
            val curves = ProgressTab.Curves.of(history, history.any { (_, log) -> log.sets.any { it.kg > 0 } })
            val timed = history.first().second.timed
            val panel = MiniUi.column(activity)
            fun show(at: Int) {
                panel.removeAllViews()
                panel.addView(LineChart(activity, curves[at].second, Ui.SHEET) { if (curves.size > 1) "${Fmt.kg(Math.round(it * 10) / 10f)} kg" else if (timed) "${it.toInt()} s" else "${it.toInt()} rep" }, LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(activity, 170)))
            }
            if (curves.size > 1) box.addView(Ui.chips(activity, curves.map { it.first }, 0, ::show), gap(activity, 14))
            box.addView(panel, gap(activity, 10))
            show(0)
        }
        history.take(8).forEach { (session, log) ->
            box.addView(Ui.text(activity, TrainActivity.day(session.id), 13f, Ui.MUTED), gap(activity, 10))
            box.addView(Ui.text(activity, log.sets.joinToString("   ") { it.label(log.timed) }, 16f))
        }
        if (history.isEmpty()) box.addView(Ui.text(activity, "Todavía no lo hiciste.", 15f), gap(activity, 10))
        box.addView(Ui.wideButton(activity, "Ver cómo se hace", Ui.FIELD, Color.WHITE) {
            try { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode("$name técnica correcta")))) }
            catch (_: android.content.ActivityNotFoundException) { toast(activity, "No hay con qué abrirlo.") }
        }, gap(activity, 18))
    }

    // --- Rutinas ---

    fun edit(activity: Activity, old: Routine?, done: () -> Unit) {
        val exercises = old?.exercises.orEmpty().toMutableList()
        Ui.sheet(activity, if (old == null) "Nueva rutina" else "Editar rutina", 0.88f, dim = true) { dialog, box ->
            val name = Ui.field(activity, "Nombre (ej. Piernas)").apply { setText(old?.name.orEmpty()) }
            box.addView(name)
            val rows = MiniUi.column(activity)
            fun paint() {
                rows.removeAllViews()
                exercises.forEachIndexed { i, e ->
                    rows.addView(line(activity, e, Player(activity).kg) {
                        exercise(activity, e, i, exercises.size) { new, move ->
                            when {
                                new == null -> exercises.removeAt(i)
                                move != 0 -> { exercises.removeAt(i); exercises.add(i + move, new) }
                                else -> exercises[i] = new
                            }
                            paint()
                        }
                    }, gap(activity, 8))
                }
            }
            paint()
            box.addView(rows, gap(activity, 6))
            box.addView(Ui.wideButton(activity, "Agregar ejercicio", Ui.FIELD, Color.WHITE) {
                pickAny(activity, null, "Agregar ejercicio", custom = true) { move, text, muscle ->
                    exercises += move?.let { Wish(activity).goal.dose(it) } ?: Exercise(text, top = 12, reps = 8, muscle = muscle)
                    paint()
                }
            }, gap(activity, 10))
            box.addView(Ui.wideButton(activity, "Guardar rutina", Ui.PINK, Ui.DARK) {
                val text = name.text.toString().trim().take(40)
                if (text.isEmpty()) { name.error = "Ponele un nombre"; return@wideButton }
                if (exercises.isEmpty()) { toast(activity, "Agregá al menos un ejercicio."); return@wideButton }
                Workouts(activity).put(Routine(old?.id ?: System.currentTimeMillis(), text, exercises.toList()))
                dialog.dismiss()
                done()
            }, gap(activity, 18))
            if (old != null) box.addView(Ui.wideButton(activity, "Borrar rutina", Ui.FIELD, Ui.PINK) { Workouts(activity).removeRoutine(old.id); dialog.dismiss(); done() }, gap(activity, 10))
        }
    }

    /** [done] recibe el ejercicio (null si se quitó) y cuánto moverlo en la lista. */
    private fun exercise(activity: Activity, old: Exercise, at: Int, size: Int, done: (Exercise?, Int) -> Unit) {
        var now = old.copy(top = old.most)
        val by = if (old.timed) 5 else 1
        Ui.sheet(activity, old.name, 0.85f, dim = true) { dialog, box ->
            fun limit(value: Int) = value.coerceIn(1, Exercise.MAX_REPS)
            box.addView(stepper(activity, "Series", { "${now.sets}" }) { now = now.copy(sets = (now.sets + it).coerceIn(1, 20)) })
            // Los dos extremos del rango se empujan, así nunca quedan al revés.
            lateinit var high: LinearLayout
            val low = stepper(activity, if (old.timed) "Segundos, desde" else "Repeticiones, desde", { "${now.reps}" }) { now = limit(now.reps + it * by).let { r -> now.copy(reps = r, top = maxOf(r, now.top)) }; refresh(high) }
            high = stepper(activity, if (old.timed) "Segundos, hasta" else "Repeticiones, hasta", { "${now.top}" }) { now = limit(now.top + it * by).let { r -> now.copy(top = r, reps = minOf(r, now.reps)) }; refresh(low) }
            box.addView(low, gap(activity, 4))
            box.addView(high, gap(activity, 4))
            box.addView(stepper(activity, "Peso", { if (now.kg > 0) "${Fmt.kg(now.kg)} kg" else "sin peso" }) { now = now.copy(kg = (now.kg + it * 2.5f).coerceIn(0f, 999f)) }, gap(activity, 4))
            box.addView(stepper(activity, "Descanso", { Fmt.time(now.rest) }) { now = now.copy(rest = (now.rest + it * 15).coerceIn(0, 600)) }, gap(activity, 4))
            fun save(move: Int) { dialog.dismiss(); done(now, move) }
            box.addView(Ui.wideButton(activity, "Listo", Ui.PINK, Ui.DARK) { save(0) }, gap(activity, 16))
            val more = buildList {
                if (at > 0) add(Ui.Action(R.drawable.l_arrow_up, "Subir") { save(-1) })
                if (at < size - 1) add(Ui.Action(R.drawable.l_arrow_down, "Bajar") { save(1) })
                add(Ui.Action(R.drawable.l_trash, "Quitar", "Quitar de la rutina", Ui.PINK) { dialog.dismiss(); done(null, 0) })
            }
            box.addView(Ui.actions(activity, more), gap(activity, 10))
        }
    }

    // --- Números ---

    /** Nombre, menos, valor y más. Con [type], tocar el valor deja escribirlo. */
    fun stepper(activity: Activity, name: String, value: () -> String, type: (() -> Unit)? = null, step: (Int) -> Unit): LinearLayout = MiniUi.row(activity).apply {
        val shown = MiniUi.title(activity, value(), 24f).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(activity, 48)
            if (type != null) {
                background = Ui.pressable(Color.TRANSPARENT, 0f)
                contentDescription = "$name: ${value()}. Tocá para escribir"
                setOnClickListener { type() }
            }
        }
        tag = Runnable { shown.text = value() }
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

    private fun refresh(stepper: LinearLayout) = (stepper.tag as Runnable).run()

    fun number(activity: Activity, title: String, value: Float, range: ClosedFloatingPointRange<Float>, decimals: Boolean, done: (Float) -> Unit): Dialog = Ui.sheet(activity, title, 0.6f, dim = true) { dialog, box ->
        val field = Ui.field(activity, title).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setRawInputType(InputType.TYPE_CLASS_NUMBER or if (decimals) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
            imeOptions = EditorInfo.IME_ACTION_DONE
            setText(Fmt.kg(value))
            setSelectAllOnFocus(true)
        }
        fun save() {
            val n = field.text.toString().trim().replace(',', '.').toFloatOrNull()
            if (n == null || n !in range || (!decimals && n % 1f != 0f)) { field.error = "Entre ${Fmt.kg(range.start)} y ${Fmt.kg(range.endInclusive)}"; return }
            dialog.dismiss()
            done(Math.round(n * 10) / 10f)
        }
        field.setOnEditorActionListener { _, _, _ -> save(); true }
        box.addView(field)
        box.addView(Ui.wideButton(activity, "Listo", Ui.PINK, Ui.DARK, ::save), gap(activity, 16))
        field.requestFocus()
        // El teclado se pide con el panel ya puesto: si salen juntos, a veces el panel queda detrás del teclado.
        field.postDelayed({ if (dialog.isShowing) activity.getSystemService(InputMethodManager::class.java).showSoftInput(field, 0) }, 300)
    }
}
