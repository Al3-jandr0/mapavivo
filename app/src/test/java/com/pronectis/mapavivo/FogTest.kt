package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FogTest {
    private val lat = -34.6037
    private val lon = -58.3816

    @Test fun destapaUnCirculo() {
        val grid = FogGrid()
        val fresh = grid.reveal(lat, lon)
        assertEquals(fresh, grid.size)
        assertEquals("la segunda vez no hay nada nuevo", 0, grid.reveal(lat, lon))
        // Un círculo de 60 metros son 0,0113 km².
        assertEquals(0.0113, grid.area(), 0.003)
        assertEquals(1f, grid.share(lat, lon, 50.0), 0f)
        assertEquals(0.0036f, grid.share(lat, lon, 1000.0), 0.001f)
        assertTrue(grid.has(FogGrid.column(lon).toInt(), FogGrid.line(lat).toInt()))
        assertEquals(lat, FogGrid.latitude(FogGrid.line(lat)), 1e-9)
    }

    @Test fun elBordeEsUnHuecoCerrado() {
        val grid = FogGrid()
        grid.reveal(lat, lon)
        val loop = grid.loops().single()
        assertTrue("va en el sentido del reloj", FogGrid.area(loop) > 0)
        // Las esquinas se redondean: pierde un poco, nunca mucho. Está en octavos de cuadrito y es el doble.
        assertEquals(grid.size.toDouble(), FogGrid.area(loop) / 128.0, grid.size * 0.2)
    }

    @Test fun unaManzanaRodeadaQuedaTapadaAdentro() {
        val grid = FogGrid()
        // Una vuelta de unos 400 metros de lado.
        for (i in 0..40) for ((a, b) in listOf(i to 0, i to 40, 0 to i, 40 to i)) grid.reveal(lat + a * 0.0001, lon + b * 0.00012)
        val loops = grid.loops()
        assertEquals(2, loops.size)
        assertEquals("un hueco y una isla", setOf(true, false), loops.map { FogGrid.area(it) > 0 }.toSet())
        val json = org.json.JSONObject(grid.geoJson()).getJSONArray("features")
        val cover = json.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
        assertEquals("el mundo y la isla", 2, cover.length())
        assertEquals("el mundo tiene un hueco", 2, cover.getJSONArray(0).length())
        val ring = cover.getJSONArray(0).getJSONArray(1)
        assertEquals("el anillo cierra", ring.getJSONArray(0).toString(), ring.getJSONArray(ring.length() - 1).toString())
        assertEquals(2, json.getJSONObject(1).getJSONObject("geometry").getJSONArray("coordinates").length())
    }

    @Test fun cualquierFormaSeCierra() {
        val random = java.util.Random(4)
        val grid = FogGrid()
        // Puntos sueltos de un cuadrito: así aparecen todos los cruces en diagonal.
        repeat(1500) { grid.reveal(lat + random.nextInt(50) * 0.00028, lon + random.nextInt(50) * 0.000343, 16.0) }
        val loops = grid.loops()
        assertTrue(loops.size > 20)
        assertTrue(loops.all { it.size >= 6 })
        // Sumando huecos y restando islas queda la superficie, salvo por lo redondeado.
        val total = loops.sumOf { FogGrid.area(it) } / 128.0
        assertEquals(grid.size.toDouble(), total, grid.size * 0.25)
    }

    @Test fun guardaYLee() {
        val grid = FogGrid()
        for (i in 0..200) grid.reveal(lat + i * 0.0003, lon - i * 0.0004)
        val text = grid.toJson().toString()
        val back = FogGrid.fromJson(org.json.JSONObject(text))
        assertEquals(grid.size, back.size)
        assertEquals(grid.geoJson().length, back.geoJson().length)
        assertEquals(grid.area(), back.area(), 1e-9)
        assertTrue("${text.length} letras", text.length < 40_000)
    }

    @Test fun taparYDeshacer() {
        val grid = FogGrid()
        grid.reveal(lat, lon, 500.0)
        val before = grid.copy()
        grid.cover(lat, lon, 200.0)
        assertEquals(0f, grid.share(lat, lon, 150.0), 0f)
        assertEquals("queda una rosca", 2, grid.loops().size)
        assertEquals("la copia no cambió", 1, before.loops().size)
        assertEquals(before.size, FogGrid.fromJson(before.toJson()).size)
        grid.cover(lat, lon, 600.0)
        assertEquals(0, grid.size)
        assertTrue(grid.loops().isEmpty())
    }

    @Test fun cadaPaletaTieneSusSonidos() {
        for (set in World.entries.map { SoundSet.of(it) } + SoundSet.entries) for (cue in Cue.entries)
            assertTrue(set.path(cue), java.io.File("src/main/assets/" + set.path(cue)).length() > 500)
    }

    @Test fun cuantoPaga() {
        assertEquals(0, Pay.explore(99))
        assertEquals(5, Pay.explore(100))
        assertEquals(30, Pay.explore(5000))
    }

    @Test fun unaCiudadEnteraEsRapida() {
        val grid = FogGrid()
        // 300 km de calles en cuadrícula.
        for (street in 0 until 60) for (i in 0..250) grid.reveal(lat + street * 0.002, lon + i * 0.00022)
        val start = System.nanoTime()
        val size = grid.geoJson().length
        val ms = (System.nanoTime() - start) / 1_000_000
        println("ciudad: ${grid.size} cuadritos, $size letras, $ms ms")
        assertTrue("$ms ms", ms < 1500)
    }
}
