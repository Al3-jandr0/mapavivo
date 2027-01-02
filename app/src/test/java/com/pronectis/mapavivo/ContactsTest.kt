package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsTest {
    private val ana = Contact(7, "Ana María López", "+54 11 5555-0101", Bond.FAMILIA, "Timbre 2", 99)

    @Test fun idaYVuelta() {
        assertEquals(ana, Contact.fromJson(ana.toJson()))
        assertNull(Contact.fromJson(ana.copy(placeId = null).toJson()).placeId)
    }

    @Test fun iniciales() {
        assertEquals("AL", ana.initials)
        assertEquals("J", Contact(1, " juan ").initials)
        assertEquals("", Contact(1, "").initials)
        assertEquals("😀", Contact(1, "😀").initials)
    }

    @Test fun busca() {
        assertTrue(ana.matches(App.plain("lópez")))
        assertTrue("sin importar espacios ni guiones", ana.matches("55550101"))
        assertTrue(ana.matches("timbre"))
        assertFalse(ana.matches("pedro"))
        assertFalse("dos números no alcanzan", ana.matches("55"))
    }

    @Test fun ordenSinTildes() = assertEquals(listOf("Ángel", "beto", "Carla"), Contact.sorted(listOf(Contact(1, "Carla"), Contact(2, "beto"), Contact(3, "Ángel"))).map { it.name })
}
