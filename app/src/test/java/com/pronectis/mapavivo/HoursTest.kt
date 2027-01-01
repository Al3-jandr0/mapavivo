package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class HoursTest {
    // 2027-01-01 es viernes.
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2027, 1, day, hour, minute)
    private fun status(text: String, now: LocalDateTime) = Hours.parse(text)!!.status(now).second

    @Test fun cortado() {
        val text = "Mo-Fr 09:00-13:00,16:00-20:00; Sa 09:00-13:00"
        assertEquals("Abierto, cierra a las 13:00", status(text, at(1, 10)))
        assertEquals("Cerrado, abre a las 16:00", status(text, at(1, 13)))
        assertEquals("Cerrado, abre mañana a las 9:00", status(text, at(1, 21)))
        assertEquals("Cerrado, abre el lunes a las 9:00", status(text, at(2, 14)))
        assertEquals(listOf("Lunes a viernes: 9:00 a 13:00 y 16:00 a 20:00", "Sábado: 9:00 a 13:00", "Domingo: cerrado"), Hours.parse(text)!!.lines())
    }

    @Test fun pasaLaMedianoche() {
        assertEquals("Abierto, cierra a las 2:00", status("Fr,Sa 20:00-02:00", at(2, 1)))
        assertEquals("Abierto, cierra a las 2:00", status("Fr,Sa 20:00-02:00", at(3, 1)))
        assertEquals("Cerrado, abre el viernes a las 20:00", status("Fr,Sa 20:00-02:00", at(3, 2)))
        assertEquals("Abierto, cierra a las 0:00", status("08:00-24:00", at(1, 23)))
    }

    @Test fun formas() {
        assertEquals("Abierto las 24 horas", status("24/7", at(1, 3)))
        assertEquals("Cerrado, abre el lunes a las 10:00", status("Mo-Fr 10:00-12:00, Sa 10:00-11:00; PH off", at(2, 12)))
        assertEquals("Abierto, cierra a las 18:00", status("Mo, We, Fr 10:00-18:00", at(1, 12)))
        assertEquals("Abierto, cierra a las 20:00", status("Mo-Su 10:00-20:00; Su off", at(2, 12)))
        assertEquals("Cerrado, abre mañana a las 10:00", status("Mo-Su 10:00-20:00; Su off", at(3, 12)))
        assertEquals(listOf("Todos los días: 10:00 a 20:00"), Hours.parse("10:00-20:00")!!.lines())
        assertEquals("Abierto, cierra a las 20:00", status("Fr-Mo 10:00-20:00", at(3, 12)))
    }

    @Test fun loQueNoSeEntiende() = listOf("Jan-Mar 10:00-12:00", "sunrise-sunset", "by appointment", "Mo-Fr 10:00+", "").forEach { assertNull(it, Hours.parse(it)) }
}
