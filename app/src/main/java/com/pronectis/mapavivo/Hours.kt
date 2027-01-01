package com.pronectis.mapavivo

import java.time.DayOfWeek
import java.time.LocalDateTime

/**
 * Horario de un negocio, leído del formato de OpenStreetMap ("Mo-Fr 09:00-13:00,16:00-20:00; Sa 09:00-13:00").
 * Entiende lo común; con fechas, estaciones o comentarios [parse] devuelve null y se muestra el texto original.
 */
class Hours private constructor(private val week: Map<DayOfWeek, List<IntRange>>) {
    /** Cada tramo en minutos desde la medianoche de su día; si cierra después de las doce, pasa de 1440. */
    private fun on(day: DayOfWeek) = week[day].orEmpty()

    /** "Abierto, cierra a las 20:00" o "Cerrado, abre mañana a las 9:00". */
    fun status(now: LocalDateTime): Pair<Boolean, String> {
        if (week.size == 7 && week.values.all { it == listOf(0..DAY) }) return true to "Abierto las 24 horas"
        val minute = now.hour * 60 + now.minute
        val today = now.dayOfWeek
        val open = on(today).firstOrNull { minute in it.first until it.last }?.last
            ?: on(today.minus(1)).firstOrNull { minute + DAY in it.first until it.last }?.let { it.last - DAY }
        if (open != null) return true to "Abierto, cierra ${at(open)}"
        for (ahead in 0..7) {
            val next = on(today.plus(ahead.toLong())).filter { ahead > 0 || it.first > minute }.minOfOrNull { it.first } ?: continue
            val day = when (ahead) { 0 -> ""; 1 -> "mañana "; else -> "el ${NAMES[today.plus(ahead.toLong()).ordinal]} " }
            return false to "Cerrado, abre ${day}${at(next)}"
        }
        return false to "Cerrado"
    }

    /** La semana en pocos renglones: los días seguidos con el mismo horario van juntos. */
    fun lines(): List<String> {
        val out = mutableListOf<String>()
        var from = 0
        while (from < 7) {
            val spans = on(DayOfWeek.of(from + 1))
            var to = from
            while (to < 6 && on(DayOfWeek.of(to + 2)) == spans) to++
            val days = if (from == 0 && to == 6) "Todos los días" else if (from == to) NAMES[from] else "${NAMES[from]} ${if (to == from + 1) "y" else "a"} ${NAMES[to]}"
            out += days.replaceFirstChar { it.uppercase() } + ": " + if (spans.isEmpty()) "cerrado" else spans.joinToString(" y ") { if (it == 0..DAY) "24 horas" else "${clock(it.first)} a ${clock(it.last)}" }
            from = to + 1
        }
        return out
    }

    companion object {
        private const val DAY = 24 * 60
        private val NAMES = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
        private val CODES = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        private const val D = "(?:Mo|Tu|We|Th|Fr|Sa|Su|PH|SH)"
        private const val T = "\\d{1,2}:\\d{2}\\s*-\\s*\\d{1,2}:\\d{2}"
        private val RULE = Regex("(?:($D(?:\\s*-\\s*$D)?(?:\\s*,\\s*$D(?:\\s*-\\s*$D)?)*)\\s*:?\\s*)?(24/7|off|closed|$T(?:\\s*,\\s*$T)*)?")

        private fun at(minutes: Int) = (if (minutes / 60 % 24 == 1) "a la " else "a las ") + clock(minutes)
        private fun clock(minutes: Int) = (minutes % DAY).let { "%d:%02d".format(java.util.Locale.ROOT, it / 60, it % 60) }

        fun parse(text: String): Hours? {
            val week = mutableMapOf<DayOfWeek, List<IntRange>>()
            // "… 13:00, Sa 10:00-12:00" es otra regla; "Mo, We 10:00" no.
            val rules = text.trim().replace(Regex("(?<=\\d|off|closed)\\s*,\\s*(?=$D)"), ";").split(";").map { it.trim() }.filter { it.isNotEmpty() }
            for (rule in rules) {
                val (days, times) = (RULE.matchEntire(rule) ?: return null).destructured
                if (days.isEmpty() && times.isEmpty()) return null
                val spans = when (times) {
                    "off", "closed" -> emptyList()
                    "", "24/7" -> listOf(0..DAY)
                    else -> times.split(",").map { span ->
                        val (a, b) = span.split("-").map { it.trim().split(":").let { (h, m) -> h.toInt() * 60 + m.toInt() } }
                        if (a > DAY || b > 2 * DAY) return null
                        a..if (b <= a) b + DAY else b
                    }.sortedBy { it.first }
                }
                val which = if (days.isEmpty()) CODES.indices.toList() else days.split(",").flatMap { part ->
                    val ends = part.trim().split("-").map { it.trim() }
                    // Feriados y vacaciones no se saben desde acá.
                    if (ends.any { it == "PH" || it == "SH" }) return@flatMap emptyList()
                    val a = CODES.indexOf(ends.first())
                    val b = CODES.indexOf(ends.last())
                    generateSequence(a) { if (it == b) null else (it + 1) % 7 }.toList()
                }
                which.forEach { week[DayOfWeek.of(it + 1)] = spans }
            }
            return if (week.isEmpty()) null else Hours(week)
        }
    }
}
