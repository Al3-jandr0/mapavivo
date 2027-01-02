package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticesTest {
    private fun one(app: String, summary: Boolean = false, counts: Boolean = true) = Notice(app, summary, counts)
    private val minute = 60_000L

    @Test fun cuentaSinElResumenDelGrupo() {
        val counts = NoticeRules.count(listOf(one("chat"), one("chat"), one("chat", summary = true), one("correo", summary = true), one("descarga", counts = false)))
        assertEquals(mapOf("chat" to 2, "correo" to 1), counts)
    }

    @Test fun eligeLaQueSuena() {
        val now = 100 * minute
        assertEquals(1, NoticeRules.pick(listOf(2 to now, 3 to 0L), now)) // 2: en pausa, 3: sonando
        assertEquals(0, NoticeRules.pick(listOf(2 to now - 9 * minute), now))
        assertNull(NoticeRules.pick(listOf(2 to now - 11 * minute, 1 to now, 0 to now), now))
    }

    private fun song(playing: Boolean, length: Long, from: Long) = Song("x", "", "", null, playing, length, from, 1_000, 1f, back = true, next = true)

    @Test fun avanzaSoloSiSuena() {
        assertEquals(0.5f, song(true, 10_000, 3_000).progress(3_000)!!, 0.001f)
        assertEquals(0.3f, song(false, 10_000, 3_000).progress(9_000)!!, 0.001f)
        assertEquals(1f, song(true, 10_000, 3_000).progress(99_000)!!, 0.001f)
        assertNull(song(true, 0, 3_000).progress(3_000))
    }
}
