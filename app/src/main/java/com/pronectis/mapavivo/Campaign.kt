package com.pronectis.mapavivo

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Lo que se mide solo, con lo que ya se anota en misiones y en Entrenar. */
enum class Measure { GYM, RUN, MISSIONS, DAYS }

/** Una meta que se mide sola. [target] va en metros para las salidas y de a uno en lo demás. */
data class Aim(val kind: Measure, val target: Int, val stat: Stat? = null) {
    val glyph get() = stat?.glyph ?: when (kind) {
        Measure.GYM -> R.drawable.l_dumbbell
        Measure.RUN -> R.drawable.l_run
        Measure.MISSIONS -> R.drawable.l_flag
        Measure.DAYS -> R.drawable.l_flame
    }

    /** "2,4 de 8 km" o "1 de 3". */
    fun label(done: Int) = if (kind == Measure.RUN) "${Fmt.km(minOf(done, target).toDouble())} de ${target / 1000} km" else "${minOf(done, target)} de $target"

    fun part(done: Int) = (done / target.toFloat()).coerceIn(0f, 1f)

    /** Qué cuenta. */
    fun counts(player: Player) = when (kind) {
        Measure.GYM -> "Cuentan los entrenamientos de gimnasio desde 15 minutos."
        Measure.RUN -> "Cuenta todo lo que corras, camines o pedalees con Entrenar."
        Measure.MISSIONS -> if (stat == null) "Cuenta cualquier misión que cumplas." else "Cuentan las misiones que mejoran ${player.title(stat)}."
        Measure.DAYS -> "Cuenta cada día con una misión cumplida o un entrenamiento."
    }

    fun toJson(): JSONObject = JSONObject().put("g", kind.name).put("x", target).putOpt("st", stat?.name)

    companion object {
        fun fromJson(o: JSONObject) = Aim(Measure.valueOf(o.getString("g")), o.getInt("x").coerceAtLeast(1), if (o.has("st")) Stat.of(o.getString("st")) else null)
    }
}

/** Todo lo hecho, en orden. Los premios de rachas, contratos e historias no cuentan: si no, se pagarían entre ellos. */
class Log(gains: List<Gain>, runs: List<Run>) {
    val deeds = gains.filter { (it.id.firstOrNull() ?: ' ') in "mgs" }.sortedBy { it.at }
    private val runs = runs.sortedBy { it.id }

    /** Cuánto se hizo de [aim] entre dos momentos, y cuándo se llegó, si se llegó. */
    fun measure(aim: Aim, from: Long, until: Long = Long.MAX_VALUE): Pair<Int, Long?> {
        val steps: List<Pair<Long, Int>> = when (aim.kind) {
            Measure.RUN -> runs.filter { it.id in from until until }.map { it.id to it.meters }
            Measure.GYM -> deeds.filter { it.id[0] == 'g' && it.at in from until until }.map { it.at to 1 }
            Measure.MISSIONS -> deeds.filter { it.id[0] == 'm' && it.at in from until until && (aim.stat == null || it.stat == aim.stat) }.map { it.at to 1 }
            Measure.DAYS -> deeds.filter { it.at in from until until }.distinctBy { it.day }.map { it.at to 1 }
        }
        var sum = 0
        var reached: Long? = null
        for ((at, amount) in steps) {
            sum += amount
            if (reached == null && sum >= aim.target) reached = at
        }
        return sum to reached
    }
}

/** Días seguidos con algo hecho. Un día libre por semana no la corta, y los del Refugio no cuentan. */
class Streak(val count: Int, val bonuses: List<Gain>) {
    companion object {
        /** Días seguidos y lo que pagan. */
        val STEPS = listOf(7 to 30, 30 to 100, 100 to 300)
        private const val FREE_EVERY = 7

        fun of(deeds: List<Gain>, rests: List<Rest>, today: LocalDate): Streak {
            fun resting(day: LocalDate) = rests.any { day >= it.start && day <= (it.end ?: today) }
            var start: LocalDate? = null
            var last: LocalDate? = null
            var free: LocalDate? = null
            var count = 0
            val bonuses = mutableListOf<Gain>()
            /** Los días sin nada desde el último hasta antes de [day]: si alcanza con el libre de la semana, la racha sigue. */
            fun holds(day: LocalDate): Boolean {
                val missed = generateSequence(last!!.plusDays(1)) { it.plusDays(1) }.takeWhile { it < day }.filter { !resting(it) }.take(2).toList()
                if (missed.isEmpty()) return true
                if (missed.size > 1 || free?.let { missed[0] < it.plusDays(FREE_EVERY.toLong()) } == true) return false
                free = missed[0]
                return true
            }
            for (deed in deeds.distinctBy { it.day }) {
                if (deed.day > today) break
                if (last == null || !holds(deed.day)) { start = deed.day; count = 0; free = null }
                last = deed.day
                count++
                STEPS.firstOrNull { it.first == count }?.let { (days, pay) ->
                    bonuses += Gain("r${start!!.toEpochDay()}-$days", deed.at, "Racha de $days días", pay, deed.stat)
                }
            }
            return Streak(if (last != null && holds(today)) count else 0, bonuses)
        }
    }
}

/** Los tres contratos de una semana: uno de moverse, uno de constancia y uno de la estadística más floja. */
data class Week(val monday: LocalDate, val aims: List<Aim>, val swapped: Boolean) {
    val from get() = millis(monday)
    val until get() = millis(monday.plusDays(7))

    fun gains(log: Log, player: Player): List<Gain> = aims.mapIndexedNotNull { i, aim ->
        log.measure(aim, from, until).second?.let { Gain("c${monday.toEpochDay()}-$i", it, "Contrato: ${title(aim, player)}", PAY, stat(aim)) }
    }

    fun toJson(): JSONObject = JSONObject().put("l", monday.toEpochDay()).put("c", JSONArray(aims.map { it.toJson() })).put("x", swapped)

    companion object {
        const val PAY = 50
        private val SOFT = listOf(Stat.CONCENTRACION, Stat.CARISMA, Stat.CALLE)

        fun fromJson(o: JSONObject) = Week(LocalDate.ofEpochDay(o.getLong("l")), o.getJSONArray("c").let { a -> (0 until a.length()).map { Aim.fromJson(a.getJSONObject(it)) } }, o.optBoolean("x"))
        fun millis(day: LocalDate) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        private fun stat(aim: Aim) = aim.stat ?: when (aim.kind) { Measure.GYM -> Stat.FUERZA; Measure.RUN -> Stat.RESISTENCIA; else -> Stat.CONCENTRACION }

        fun title(aim: Aim, player: Player) = when (aim.kind) {
            Measure.GYM -> "Gimnasio ${aim.target} veces"
            Measure.RUN -> "${aim.target / 1000} km a pie o en bici"
            Measure.MISSIONS -> "${aim.target} misiones" + (aim.stat?.let { " de ${player.title(it)}" } ?: "")
            Measure.DAYS -> "${aim.target} días con algo hecho"
        }

        /** Un poco más que el promedio de las últimas cuatro semanas, dentro de lo razonable. */
        fun aim(kind: Measure, stat: Stat?, log: Log, monday: LocalDate): Aim {
            val usual = log.measure(Aim(kind, 1, stat), millis(monday.minusWeeks(4)), millis(monday)).first / 4f
            return Aim(kind, when {
                kind == Measure.GYM -> (usual.roundToInt() + 1).coerceIn(2, 5)
                kind == Measure.RUN -> ceil(usual * 1.1f / 1000).toInt().coerceIn(3, 60) * 1000
                kind == Measure.DAYS -> (usual.roundToInt() + 1).coerceIn(3, 6)
                stat == null -> (usual.roundToInt() + 2).coerceIn(3, 15)
                else -> (usual.roundToInt() + 1).coerceIn(2, 5)
            }, stat)
        }

        fun new(log: Log, monday: LocalDate, points: Map<Stat, Int>): Week {
            val odd = Math.floorMod(monday.toEpochDay() / 7, 2L) == 1L
            val month = millis(monday.minusWeeks(4))
            fun used(kind: Measure) = log.measure(Aim(kind, 1), month, millis(monday)).first > 0
            val gym = used(Measure.GYM)
            // Si solo se hace una de las dos, va esa; si no, una semana cada una.
            val move = if (gym != used(Measure.RUN)) gym else odd
            return Week(monday, listOf(
                aim(if (move) Measure.GYM else Measure.RUN, null, log, monday),
                aim(if (odd) Measure.DAYS else Measure.MISSIONS, null, log, monday),
                aim(Measure.MISSIONS, SOFT.minByOrNull { points[it] ?: 0 }!!, log, monday),
            ), false)
        }

        /** La otra opción para el contrato [slot], siempre con algo por hacer. */
        fun swap(week: Week, slot: Int, log: Log): Week {
            val old = week.aims[slot]
            val other = when (slot) {
                0 -> aim(if (old.kind == Measure.GYM) Measure.RUN else Measure.GYM, null, log, week.monday)
                1 -> aim(if (old.kind == Measure.DAYS) Measure.MISSIONS else Measure.DAYS, null, log, week.monday)
                else -> aim(Measure.MISSIONS, SOFT[(SOFT.indexOf(old.stat) + 1) % SOFT.size], log, week.monday)
            }
            val done = log.measure(other, week.from, week.until).first
            val target = if (other.kind == Measure.RUN) maxOf(other.target, (done / 1000 + 1) * 1000)
                else maxOf(other.target, done + 1).let { if (other.kind == Measure.DAYS) it.coerceAtMost(7) else it }
            return week.copy(aims = week.aims.mapIndexed { i, a -> if (i == slot) other.copy(target = target) else a }, swapped = true)
        }
    }
}

/** Un capítulo: con [aim] se mide solo; sin eso es una misión que se marca a mano. */
data class Chapter(val title: String, val aim: Aim? = null) {
    fun toJson(): JSONObject = JSONObject().put("t", title).putOpt("a", aim?.toJson())
    companion object { fun fromJson(o: JSONObject) = Chapter(o.getString("t"), o.optJSONObject("a")?.let(Aim::fromJson)) }
}

/** Una historia empezada. [at]: el capítulo en curso, desde [since]; [ended]: cuándo se terminó, o 0. */
data class Story(val id: Long, val plan: String, val title: String, val stat: Stat, val chapters: List<Chapter>, val at: Int = 0, val since: Long = id, val ended: Long = 0) {
    val glyph get() = StoryPlan.all.firstOrNull { it.id == plan }?.glyph ?: R.drawable.l_clapperboard
    val now get() = chapters.getOrNull(at)
    val prize get() = prize(chapters.size)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("p", plan).put("t", title).put("st", stat.name).put("c", JSONArray(chapters.map { it.toJson() }))
        .put("en", at).put("de", since).put("fin", ended)

    companion object {
        /** Lo que paga un capítulo que se mide solo; los otros pagan como cualquier misión importante. */
        const val STEP = 25
        fun prize(chapters: Int) = 50 + 25 * chapters

        fun fromJson(o: JSONObject): Story {
            val chapters = o.getJSONArray("c").let { a -> (0 until a.length()).map { Chapter.fromJson(a.getJSONObject(it)) } }
            val ended = o.optLong("fin")
            return Story(o.getLong("id"), o.optString("p"), o.getString("t"), Stat.of(o.optString("st")), chapters,
                o.getInt("en").coerceIn(0, if (ended > 0) chapters.size else (chapters.size - 1).coerceAtLeast(0)), o.getLong("de"), ended)
        }
    }
}

/** Una historia para empezar. */
class StoryPlan(val id: String, val title: String, val about: String, val glyph: Int, val stat: Stat, val chapters: List<Chapter>) {
    companion object {
        private fun todo(title: String) = Chapter(title)
        private fun gym(title: String, times: Int) = Chapter(title, Aim(Measure.GYM, times))
        private fun run(title: String, km: Int) = Chapter(title, Aim(Measure.RUN, km * 1000))
        private fun days(title: String, days: Int) = Chapter(title, Aim(Measure.DAYS, days))
        private fun missions(title: String, count: Int, stat: Stat? = null) = Chapter(title, Aim(Measure.MISSIONS, count, stat))

        val all = listOf(
            StoryPlan("fierros", "Fierros", "De cero a tener una rutina de gimnasio.", R.drawable.l_dumbbell, Stat.FUERZA, listOf(
                todo("Armá tu rutina en Entrenar"), gym("El primer entrenamiento", 1), gym("Agarrarle el ritmo", 3), todo("Batí un récord en cualquier ejercicio"), gym("Ya sos parte del lugar", 6))),
            StoryPlan("kilometros", "Kilómetros", "Conocer la zona a pie o en bici.", R.drawable.l_route, Stat.RESISTENCIA, listOf(
                run("Reconocer el barrio", 3), run("Un poco más lejos", 5), todo("Salí por una calle que nunca usaste"), run("El barrio te queda chico", 10), run("Cruzar la ciudad", 20))),
            StoryPlan("golpe", "El golpe", "Preparar un examen o una entrega grande.", R.drawable.l_target, Stat.CONCENTRACION, listOf(
                todo("Definí el objetivo y la fecha"), todo("Juntá todo el material"), todo("Repartí el trabajo en días"), missions("Los preparativos", 4, Stat.CONCENTRACION), todo("Ensayo general"), todo("El día del golpe"))),
            StoryPlan("banda", "La banda", "Volver a ver a los tuyos.", R.drawable.l_users, Stat.CARISMA, listOf(
                todo("Escribile a alguien que hace mucho no ves"), todo("Llamá a tu familia"), todo("Armá una juntada"), missions("Mantener el contacto", 3, Stat.CARISMA), todo("Invitá a alguien a comer"))),
            StoryPlan("papeles", "Papeles en regla", "Sacarte de encima los trámites.", R.drawable.l_note, Stat.CALLE, listOf(
                todo("Hacé la lista de trámites pendientes"), todo("Juntá los papeles"), todo("Sacá el turno que falta"), todo("Hacé el trámite más viejo"), todo("Pagá lo que vence este mes"))),
            StoryPlan("base", "Base de operaciones", "Dejar la casa lista.", R.drawable.l_home, Stat.CALLE, listOf(
                todo("Sacá lo que no usás"), todo("Ordená tu cuarto"), todo("Limpiá la cocina a fondo"), todo("Arreglá eso que está roto"), todo("Invitá a alguien a la base"))),
            StoryPlan("constancia", "Todos los días", "Hacer algo, aunque sea poco, sin aflojar.", R.drawable.l_flame, Stat.CONCENTRACION, listOf(
                days("Arrancar", 3), days("Tomar envión", 5), missions("Limpiar la lista", 10), days("Que ya salga solo", 10))),
        )
    }
}

/** Rachas, contratos de la semana e historias. Se guardan con la ficha y se pagan solos en [sync]. */
object Campaign {
    const val WEEK = "contratos"
    const val STORIES = "historias"
    const val MAX_STORIES = 3

    private fun sp(context: Context) = context.getSharedPreferences("ficha", Context.MODE_PRIVATE)
    fun monday(day: LocalDate = LocalDate.now()): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    fun log(context: Context) = Log(Player(context).gains(), Workouts(context).runs())
    fun streak(context: Context, log: Log = log(context)) = Streak.of(log.deeds, Player(context).rests(), LocalDate.now())

    fun week(context: Context): Week? = try { sp(context).getString(WEEK, null)?.let { Week.fromJson(JSONObject(it)) } } catch (_: JSONException) { null } catch (_: RuntimeException) { null }
    private fun save(context: Context, week: Week) = sp(context).edit().putString(WEEK, week.toJson().toString()).apply()

    fun stories(context: Context): List<Story> = try {
        JSONArray(sp(context).getString(STORIES, null) ?: "[]").let { a -> (0 until a.length()).map { Story.fromJson(a.getJSONObject(it)) } }
    } catch (_: JSONException) { emptyList() } catch (_: RuntimeException) { emptyList() }
    private fun save(context: Context, stories: List<Story>) = sp(context).edit().putString(STORIES, JSONArray(stories.map { it.toJson() }).toString()).apply()

    /** Cumple una misión y cuenta todo lo que se ganó con eso. */
    fun complete(context: Context, mission: Mission): String {
        val gain = MissionStore.complete(context, mission)
        val first = Player.news(context, gain)
        val more = sync(context)
        // Los avisos del teléfono muestran dos renglones: con más novedades, lo primero va corto.
        return if (more.isEmpty()) first else (listOf("+${gain.respect}") + more).joinToString(". ")
    }

    /** Pone al día rachas, contratos e historias con lo que se haya hecho o deshecho. Devuelve las novedades. */
    fun sync(context: Context): List<String> {
        val player = Player(context)
        player.count(Workouts(context))
        val log = log(context)
        val news = mutableListOf<String>()
        player.settle("r", streak(context, log).bonuses).forEach { news += "${it.name}: +${it.respect}" }

        val monday = monday()
        val old = week(context)
        fun pay(week: Week) = player.settle("c${week.monday.toEpochDay()}-", week.gains(log, player)).forEach { news += "${it.name}: +${it.respect}" }
        if (old != null) pay(old)
        if (old?.monday != monday) Week.new(log, monday, player.levels().mapValues { it.value.shown }).let { save(context, it); pay(it) }

        val stories = stories(context)
        val moved = stories.map { step(context, it, log, player, news) }
        if (moved != stories) save(context, moved)
        return news
    }

    private fun mission(context: Context, story: Story, chapter: Int) = MissionStore.all(context).firstOrNull { it.story == story.id && it.chapter == chapter }

    /** La misión del capítulo en curso, cuando se marca a mano. */
    private fun place(context: Context, story: Story) {
        val chapter = story.now ?: return
        if (chapter.aim != null || mission(context, story, story.at) != null) return
        MissionStore.put(context, Mission(maxOf(System.currentTimeMillis(), (MissionStore.all(context).maxOfOrNull { it.id } ?: 0) + 1), chapter.title, 2, stat = story.stat, story = story.id, chapter = story.at))
    }

    private fun step(context: Context, from: Story, log: Log, player: Player, news: MutableList<String>): Story {
        var s = from
        // Si se volvió a abrir la misión del capítulo anterior, la historia vuelve a ese capítulo.
        if (s.at > 0 && mission(context, s, s.at - 1)?.done == false) {
            mission(context, s, s.at)?.let { MissionStore.remove(context, it.id) }
            player.undo("h${s.id}")
            s = s.copy(at = s.at - 1, ended = 0)
        }
        while (s.ended == 0L) {
            val chapter = s.now ?: break
            val now = System.currentTimeMillis()
            val at = if (chapter.aim == null) { if (mission(context, s, s.at)?.done == true) now else break }
                else log.measure(chapter.aim, s.since).second ?: break
            if (chapter.aim != null) player.add(listOf(Gain("h${s.id}-${s.at}", at, "${s.title}: ${chapter.title}", Story.STEP, chapter.aim.stat ?: s.stat)))
            // Lo que cerró un capítulo no cuenta para el que sigue.
            s = s.copy(at = s.at + 1, since = at + 1)
            if (s.now == null) {
                s = s.copy(ended = now)
                player.add(listOf(Gain("h${s.id}", now, "Historia: ${s.title}", s.prize, s.stat)))
                news += "Terminaste ${s.title}: +${s.prize}"
            } else {
                place(context, s)
                news += "Sigue: ${s.now!!.title}"
            }
        }
        return s
    }

    /** False si ya hay demasiadas en curso. */
    fun start(context: Context, plan: String, title: String, stat: Stat, chapters: List<Chapter>): Boolean {
        val all = stories(context)
        if (all.count { it.ended == 0L } >= MAX_STORIES) return false
        val story = Story(System.currentTimeMillis(), plan, title, stat, chapters)
        save(context, all + story)
        place(context, story)
        return true
    }

    /** Saca la historia y su misión pendiente. Lo ganado queda. */
    fun leave(context: Context, story: Story) {
        mission(context, story, story.at)?.takeIf { !it.done }?.let { MissionStore.remove(context, it.id) }
        save(context, stories(context).filter { it.id != story.id })
    }

    /** La misión del capítulo se borró de la lista. */
    fun missing(context: Context, story: Story) = story.ended == 0L && story.now?.let { it.aim == null } == true && mission(context, story, story.at) == null
    fun putBack(context: Context, story: Story) = place(context, story)

    /** El contrato [slot] por otro; uno solo por semana. */
    fun swap(context: Context, slot: Int) { week(context)?.takeIf { !it.swapped }?.let { save(context, Week.swap(it, slot, log(context))) } }

    fun export(context: Context, data: JSONObject) { for (key in listOf(WEEK, STORIES)) sp(context).getString(key, null)?.let { data.put(key, it) } }
    fun check(data: JSONObject) {
        if (data.has(WEEK)) Week.fromJson(JSONObject(data.getString(WEEK))).also { require(it.aims.size == 3) }
        if (data.has(STORIES)) JSONArray(data.getString(STORIES)).let { a -> for (i in 0 until a.length()) Story.fromJson(a.getJSONObject(i)) }
    }
}
