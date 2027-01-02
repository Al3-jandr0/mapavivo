package com.pronectis.mapavivo

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** La solapa Historias de Misiones: la racha, los contratos de la semana y las historias. [changed] vuelve a pintar todo. */
class StoriesTab(private val activity: Activity, private val changed: () -> Unit) {
    private val player = Player(activity)
    private val log = Campaign.log(activity)
    private val today = LocalDate.now()

    private fun dp(value: Int) = Ui.dp(activity, value)
    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
    private fun below(top: Int) = MiniUi.below(activity, top)

    fun paint(box: LinearLayout) {
        paintStreak(box)
        paintContracts(box)
        val stories = Campaign.stories(activity)
        val (open, ended) = stories.partition { it.ended == 0L }
        box.addView(MiniUi.label(activity, "Historias"), below(28))
        open.forEach { story -> box.addView(card(story), below(10)) }
        val taken = open.map { it.plan }.toSet()
        val finished = ended.map { it.plan }.toSet()
        if (open.isNotEmpty()) box.addView(MiniUi.label(activity, "Para empezar", MiniUi.SUB), below(24))
        val plans = StoryPlan.all.filter { it.id !in taken }.sortedBy { it.id in finished }
        (plans.map { plan -> tile(plan.glyph, plan.title, "${plan.chapters.size} capítulos", plan.stat.color) { preview(plan) } } +
            tile(R.drawable.l_plus, "Crear la mía", "Con tus capítulos", Color.WHITE) { create() }).chunked(2).forEach { pair ->
            box.addView(LinearLayout(activity).apply {
                pair.forEachIndexed { i, tile -> addView(tile, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { if (i > 0) marginStart = dp(8) }) }
                if (pair.size == 1) addView(View(context), LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { marginStart = dp(8) })
            }, below(8))
        }
        if (ended.isEmpty()) return
        box.addView(MiniUi.label(activity, "Terminadas", MiniUi.SUB), below(24))
        ended.sortedByDescending { it.ended }.forEach { story ->
            box.addView(MiniUi.item(activity, story.glyph, story.title, "${TrainActivity.day(story.ended)} · +${story.prize}") { open(story) }, below(8))
        }
    }

    // --- Racha ---

    private fun paintStreak(box: LinearLayout) {
        val streak = Campaign.streak(activity, log)
        val next = Streak.STEPS.firstOrNull { it.first > streak.count }
        val active = log.deeds.mapTo(HashSet()) { it.day }
        box.addView(MiniUi.column(activity).apply {
            setBackgroundColor(MiniUi.FIELD)
            setPadding(dp(14), dp(12), dp(14), dp(14))
            addView(MiniUi.row(context).apply {
                addView(ImageView(context).apply { setImageResource(R.drawable.l_flame); setColorFilter(if (streak.count > 0) MiniUi.ORANGE else MiniUi.LILAC) }, LinearLayout.LayoutParams(dp(30), dp(30)))
                addView(MiniUi.title(context, when (streak.count) { 0 -> "SIN RACHA"; 1 -> "1 DÍA"; else -> "${streak.count} DÍAS" }, 30f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(8) })
                next?.let { (days, pay) -> addView(Ui.text(context, "A los $days: +$pay", 14f, MiniUi.SUB)) }
            })
            val monday = Campaign.monday(today)
            addView(LinearLayout(context).apply {
                (0L..6L).forEach { i ->
                    val day = monday.plusDays(i)
                    val on = day in active
                    addView(Ui.text(context, Repeat.NAMES[i.toInt()], 12f, if (on) MiniUi.NAVY else if (day <= today) Color.WHITE else MiniUi.LILAC, bold = on).apply {
                        gravity = Gravity.CENTER
                        background = android.graphics.drawable.GradientDrawable().apply { if (on) setColor(MiniUi.ORANGE) else setStroke(dp(1), if (day == today) Color.WHITE else MiniUi.LILAC) }
                        contentDescription = Repeat.NAMES[i.toInt()] + if (on) ": con algo hecho" else ": sin nada"
                    }, LinearLayout.LayoutParams(0, dp(28), 1f).apply { if (i > 0) marginStart = dp(4) })
                }
            }, MiniUi.below(context, 10))
            addView(Ui.text(context, "Una misión o un entrenamiento por día. Un día libre por semana no la corta.", 12f, MiniUi.SUB), MiniUi.below(context, 8))
        }, below(12))
    }

    // --- Contratos ---

    private fun paintContracts(box: LinearLayout) {
        val week = Campaign.week(activity) ?: return
        val left = ChronoUnit.DAYS.between(today, week.monday.plusDays(7))
        box.addView(MiniUi.row(activity).apply {
            addView(MiniUi.label(context, "Contratos de la semana"), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(Ui.text(context, if (left <= 1L) "Último día" else "Quedan $left días", 13f, if (left <= 2L) MiniUi.ORANGE else MiniUi.SUB))
        }, below(24))
        week.aims.forEachIndexed { slot, aim ->
            val (done, reached) = log.measure(aim, week.from, week.until)
            val ready = reached != null
            box.addView(MiniUi.row(activity).apply {
                background = Ui.pressable(MiniUi.FIELD, 0f)
                setPadding(dp(12), dp(10), dp(4), dp(10))
                addView(LevelRing(context, if (ready) R.drawable.l_check else aim.glyph, aim.part(done), if (ready) MiniUi.ORANGE else MiniUi.PINK), LinearLayout.LayoutParams(dp(50), dp(50)))
                addView(MiniUi.column(context).apply {
                    addView(Ui.text(context, Week.title(aim, player), 16f, bold = true).apply { maxLines = 2 })
                    addView(Ui.text(context, if (ready) "Cumplido · +${Week.PAY}" else "${aim.label(done)} · +${Week.PAY}", 13f, if (ready) MiniUi.ORANGE else MiniUi.SUB))
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
                if (!ready && !week.swapped) addView(MiniUi.icon(context, R.drawable.l_repeat, "Cambiar contrato: ${Week.title(aim, player)}") {
                    AlertDialog.Builder(activity).setTitle("¿Cambiar este contrato?").setMessage("Se puede cambiar uno por semana.")
                        .setPositiveButton("Cambiar") { _, _ -> Campaign.swap(activity, slot); changed() }.setNegativeButton("Cancelar", null).show()
                }.apply { background = null })
                setOnClickListener { toast(aim.counts(player)) }
            }, below(8))
        }
    }

    // --- Historias ---

    private fun progress(story: Story): String = story.now?.let { now -> now.title + (now.aim?.let { " · " + it.label(log.measure(it, story.since).first) } ?: "") } ?: "Terminada"

    /** Los capítulos que se miden solos, para la semana: no se marcan a mano. */
    fun running(): List<View> = Campaign.stories(activity).filter { it.ended == 0L && it.now?.aim != null }.map { card(it) }

    private fun card(story: Story) = MiniUi.row(activity).apply {
        background = Ui.pressable(MiniUi.FIELD, 0f)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        val inside = story.now?.aim?.let { it.part(log.measure(it, story.since).first) } ?: 0f
        addView(LevelRing(context, story.glyph, (story.at + inside) / story.chapters.size, story.stat.color), LinearLayout.LayoutParams(dp(50), dp(50)))
        addView(MiniUi.column(context).apply {
            addView(Ui.text(context, story.title, 16f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            addView(Ui.text(context, progress(story), 13f, MiniUi.SUB).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
        addView(MiniUi.title(context, "${minOf(story.at + 1, story.chapters.size)}/${story.chapters.size}", 20f, MiniUi.SUB))
        isFocusable = true
        setOnClickListener { open(story) }
    }

    private fun tile(glyph: Int, name: String, detail: String, color: Int, action: () -> Unit) = MiniUi.row(activity).apply {
        background = Ui.pressable(MiniUi.FIELD, 0f)
        setPadding(dp(12), dp(8), dp(8), dp(8))
        minimumHeight = dp(64)
        isFocusable = true
        addView(ImageView(context).apply { setImageResource(glyph); setColorFilter(color) }, LinearLayout.LayoutParams(dp(22), dp(22)))
        addView(MiniUi.column(context).apply {
            addView(Ui.text(context, name, 14f, bold = true).apply { maxLines = 2 })
            addView(Ui.text(context, detail, 12f, MiniUi.SUB).apply { maxLines = 1 })
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(10) })
        setOnClickListener { action() }
    }

    /** Un capítulo en la lista de una historia. [state]: -1 hecho, 0 en curso, 1 por venir. */
    private fun chapter(text: String, state: Int, detail: String = "") = MiniUi.row(activity).apply {
        setPadding(0, dp(8), 0, dp(8))
        addView(ImageView(context).apply {
            setImageResource(if (state < 0) R.drawable.l_check else if (state == 0) R.drawable.l_play else R.drawable.l_lock)
            setColorFilter(if (state == 0) Ui.PINK else Ui.MUTED)
        }, LinearLayout.LayoutParams(dp(18), dp(18)))
        addView(MiniUi.column(context).apply {
            addView(Ui.text(context, text, 15f, if (state == 0) Color.WHITE else Ui.MUTED, bold = state == 0))
            if (detail.isNotEmpty()) addView(Ui.text(context, detail, 13f, Ui.MUTED))
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
    }

    private fun hint(chapter: Chapter) = chapter.aim?.counts(player) ?: "Queda en tus misiones para cuando la cumplas."

    private fun preview(plan: StoryPlan) = Ui.sheet(activity, plan.title, 0.7f, dim = true) { dialog, sheet ->
        sheet.addView(Ui.text(activity, plan.about, 15f))
        sheet.addView(Ui.text(activity, "${plan.chapters.size} capítulos · ${player.title(plan.stat)} · +${Story.prize(plan.chapters.size)} al terminar", 13f, Ui.MUTED), below(4))
        plan.chapters.forEachIndexed { i, chapter -> sheet.addView(if (i == 0) chapter(chapter.title, 0, hint(chapter)) else chapter("Capítulo ${i + 1}", 1), below(if (i == 0) 10 else 0)) }
        sheet.addView(Ui.wideButton(activity, "Empezar la historia", Ui.PINK, Ui.DARK) { if (start(plan.id, plan.title, plan.stat, plan.chapters)) dialog.dismiss() }, below(14))
    }

    private fun start(plan: String, title: String, stat: Stat, chapters: List<Chapter>): Boolean {
        val ok = Campaign.start(activity, plan, title, stat, chapters)
        if (ok) changed() else toast("Hasta ${Campaign.MAX_STORIES} historias a la vez. Terminá o dejá una.")
        return ok
    }

    private fun open(story: Story) = Ui.sheet(activity, story.title, 0.75f, dim = true) { dialog, sheet ->
        val done = story.ended > 0
        sheet.addView(Ui.text(activity, "${player.title(story.stat)} · +${story.prize} al terminar", 13f, Ui.MUTED))
        story.chapters.forEachIndexed { i, chapter ->
            val hidden = i > story.at && story.plan.isNotEmpty() && !done
            val detail = if (i != story.at || done) "" else listOfNotNull(chapter.aim?.label(log.measure(chapter.aim, story.since).first), hint(chapter)).joinToString(" · ")
            sheet.addView(chapter(if (hidden) "Capítulo ${i + 1}" else chapter.title, i.compareTo(story.at), detail), below(if (i == 0) 8 else 0))
        }
        if (Campaign.missing(activity, story)) sheet.addView(Ui.wideButton(activity, "Volver a poner la misión", Ui.PINK, Ui.DARK) { Campaign.putBack(activity, story); dialog.dismiss(); changed() }, below(14))
        sheet.addView(Ui.wideButton(activity, if (done) "Borrar de la lista" else "Abandonar historia", Ui.FIELD, Color.WHITE) {
            fun go() { Campaign.leave(activity, story); dialog.dismiss(); changed() }
            if (done) go() else AlertDialog.Builder(activity).setTitle("¿Abandonar ${story.title}?").setMessage("Lo que ganaste queda. Si la empezás de nuevo, arranca del primer capítulo.")
                .setPositiveButton("Abandonar") { _, _ -> go() }.setNegativeButton("Cancelar", null).show()
        }, below(14))
    }

    private fun create() = Ui.sheet(activity, "Tu historia", 0.85f, dim = true) { dialog, sheet ->
        val name = Ui.field(activity, "Nombre (ej. Mudanza)")
        val steps = Ui.field(activity, "Un capítulo por renglón").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            minLines = 4
            maxLines = 8
            gravity = Gravity.TOP
        }
        var stat = Stat.DEFAULT
        val row = LinearLayout(activity)
        fun paint() { row.removeAllViews(); row.addView(MissionSheet.stats(activity, stat) { stat = it; paint() }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f)) }
        paint()
        sheet.addView(name)
        sheet.addView(steps, below(8))
        sheet.addView(Ui.text(activity, "Cada capítulo aparece como misión cuando cumplís el anterior.", 13f, Ui.MUTED), below(8))
        sheet.addView(row, below(12))
        sheet.addView(Ui.wideButton(activity, "Empezar la historia", Ui.PINK, Ui.DARK) {
            val title = name.text.toString().trim().take(40)
            val chapters = steps.text.lines().map { it.trim().take(60) }.filter { it.isNotEmpty() }
            when {
                title.isEmpty() -> name.error = "Ponele un nombre"
                chapters.size !in 2..MAX_CHAPTERS -> steps.error = "Entre 2 y $MAX_CHAPTERS capítulos, uno por renglón"
                start("", title, stat, chapters.map { Chapter(it) }) -> dialog.dismiss()
            }
        }, below(16))
    }

    private companion object { const val MAX_CHAPTERS = 12 }
}
