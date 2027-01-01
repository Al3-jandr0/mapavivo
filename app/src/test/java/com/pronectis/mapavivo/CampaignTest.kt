package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CampaignTest {
    private val monday: LocalDate = LocalDate.of(2027, 1, 4)
    private fun at(day: Int, hour: Int = 12) = Week.millis(monday.plusDays(day.toLong())) + hour * 3_600_000L
    private fun deed(day: Int, kind: String = "m", stat: Stat = Stat.CALLE, hour: Int = 12) = Gain("$kind${at(day, hour)}", at(day, hour), "", 10, stat)
    private fun run(day: Int, meters: Int) = Run(at(day), RunKind.CORRER, 600, meters, 0, emptyList())
    private fun streak(vararg days: Int, today: Int, rests: List<Rest> = emptyList()) = Streak.of(days.map { deed(it) }, rests, monday.plusDays(today.toLong()))

    @Test fun seguidos() {
        assertEquals(3, streak(0, 1, 2, today = 2).count)
        assertEquals(3, streak(0, 1, 2, today = 3).count) // Hoy todavía no se hizo nada.
        assertEquals(0, streak(today = 3).count)
    }

    @Test fun unDiaLibrePorSemana() {
        assertEquals(4, streak(0, 1, 3, 4, today = 4).count)
        assertEquals(2, streak(0, 2, 4, 5, today = 5).count) // Dos libres en la misma semana la cortan.
        assertEquals(1, streak(0, 1, 4, today = 4).count) // Dos días seguidos también.
        assertEquals(8, streak(0, 2, 3, 4, 5, 6, 7, 9, today = 9).count)
        assertEquals(2, streak(0, 1, today = 3).count)
        assertEquals(0, streak(0, 1, today = 4).count)
    }

    @Test fun refugio() {
        val rest = listOf(Rest(monday.plusDays(2), monday.plusDays(6)))
        assertEquals(3, streak(0, 1, 7, today = 7, rests = rest).count)
    }

    @Test fun premioALosSiete() {
        val bonus = streak(0, 1, 2, 3, 4, 5, 6, 7, today = 7).bonuses.single()
        assertEquals("r${monday.toEpochDay()}-7", bonus.id)
        assertEquals(30, bonus.respect)
        assertEquals(at(6), bonus.at)
    }

    @Test fun medir() {
        val log = Log(listOf(deed(0), deed(0, hour = 15, stat = Stat.CARISMA), deed(1, "g"), deed(2, "s"), Gain("c1-0", at(3), "", 50, Stat.CALLE)), listOf(run(2, 2_000), run(3, 1_500)))
        fun measure(aim: Aim, from: Int = 0) = log.measure(aim, at(from, 0))
        assertEquals(2 to at(0, 15), measure(Aim(Measure.MISSIONS, 2)))
        assertEquals(1, measure(Aim(Measure.MISSIONS, 2, Stat.CARISMA)).first)
        assertEquals(3_500 to at(3), measure(Aim(Measure.RUN, 3_000)))
        assertEquals(3, measure(Aim(Measure.DAYS, 4)).first) // El premio del contrato no suma un día.
        assertNull(measure(Aim(Measure.GYM, 1), from = 2).second)
    }

    @Test fun contratos() {
        val deeds = (-14..-1).filter { it % 2 == 0 }.map { deed(it, "g", Stat.FUERZA) }
        val log = Log(deeds + deed(0, "g") + deed(1, "g") + deed(2, "g"), emptyList())
        val week = Week.new(log, monday, mapOf(Stat.CONCENTRACION to 50, Stat.CARISMA to 5, Stat.CALLE to 20))
        assertEquals(3, week.aims.size)
        assertEquals(Aim(Measure.GYM, 3), week.aims[0]) // 7 en cuatro semanas: 2 por semana, y uno más.
        assertEquals(Stat.CARISMA, week.aims[2].stat)
        assertNotNull(log.measure(week.aims[0], week.from, week.until).second)
        val other = Week.swap(week, 1, log)
        assertTrue(other.swapped)
        assertTrue(other.aims[1].kind != week.aims[1].kind)
        assertNull(log.measure(other.aims[1], week.from, week.until).second)
        assertEquals(week, week.copy(aims = week.aims.toList()))
    }

    @Test fun historias() {
        StoryPlan.all.forEach { plan ->
            assertTrue(plan.chapters.size in 2..12)
            assertNotNull(plan.chapters.all { it.title.length <= 60 })
        }
        assertEquals(StoryPlan.all.size, StoryPlan.all.map { it.id }.toSet().size)
    }
}
