package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TransitTest {
    private val net = File("src/main/assets/transporte/colectivos.bin").inputStream().use { BusNet.read(it) }

    @Test fun leeTodaLaRed() {
        assertTrue(net.lines.size > 300)
        // Cada línea cae en la zona que cubren los datos y tiene al menos un sentido dibujable.
        net.lines.forEach { line ->
            val box = line.bounds(Transit.ALL)
            assertNotNull(line.title, box)
            assertTrue(line.title, box!![0] > -36 && box[2] < -33.5 && box[1] > -61.5 && box[3] < -57)
        }
        assertEquals("los nombres no se repiten", net.lines.size, net.lines.map { it.id }.toSet().size)
    }

    @Test fun buscaPorNumero() {
        assertEquals("60", net.find("60").first().number)
        assertEquals("60", net.find("línea 60").first().number)
        assertEquals("60", net.find("Colectivo 60 J").first().number)
        assertTrue(net.find("15").map { it.number }.containsAll(listOf("15", "152")))
        assertEquals("la 99 quedó adentro de la 106", "106", net.find("99").first().number)
        assertEquals("Trambus T1", net.find("trambus").single().title)
        assertTrue(net.find("999").isEmpty())
        assertTrue(net.find("  ").isEmpty())
    }

    @Test fun buscaPorLugar() {
        assertTrue(net.find("lujan").isNotEmpty())
        assertTrue(net.find("Puente Saavedra").isNotEmpty())
        assertTrue(net.find("ez").isEmpty())
    }

    @Test fun lineasCerca() {
        val near = net.near(-34.6037, -58.3816, 400f) // El Obelisco.
        assertTrue(near.size > 5)
        assertEquals(near.map { it.meters }.sorted(), near.map { it.meters })
        assertTrue(near.all { it.meters <= 400f })
        val first = near.first()
        assertEquals(first.meters, net.stopOf(first.line, Transit.ALL, -34.6037, -58.3816)!!.meters, 0.1f)
        assertTrue(net.near(-38.0, -57.5, 400f).isEmpty())
    }

    @Test fun unRamalRecorreMenosQueTodos() {
        val line = net.line("60|")!!
        val all = line.bounds(Transit.ALL)!!
        line.branches.indices.forEach { i ->
            val one = line.bounds(i)!!
            assertTrue(one[0] >= all[0] && one[1] >= all[1] && one[2] <= all[2] && one[3] <= all[3])
        }
        assertFalse(line.branches.size < 2)
    }
}
