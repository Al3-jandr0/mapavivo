package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FogTest {
    private val lat = -34.6037
    private val lon = -58.3816
    /** Un metro, en grados de latitud. */
    private val metre = 1 / 111_320.0

    @Test fun pisarUnaSeccionLaDestapaEntera() {
        val fog = FogSections()
        assertTrue(fog.reveal(lat, lon))
        assertFalse("la segunda vez no es nueva", fog.reveal(lat, lon))
        assertEquals(1, fog.size)
        assertEquals("unas 23 hectáreas", 0.228, fog.area(), 0.005)
        fog.toggle(lat, lon)
        assertEquals(0, fog.size)
        fog.toggle(lat, lon)
        assertEquals(1, fog.size)
        assertEquals(lat, FogSections.latitude(FogSections.latitudeUnits(lat)), 1e-9)
        assertEquals(lon, FogSections.longitude(FogSections.longitudeUnits(lon)), 1e-9)
    }

    @Test fun cadaPuntoCaeEnLaSeccionQueSeDibuja() {
        val random = java.util.Random(7)
        repeat(300) {
            val a = lat + random.nextDouble() * 0.05
            val b = lon + random.nextDouble() * 0.05
            val loop = FogSections().apply { reveal(a, b) }.loops().single()
            assertEquals("un hexágono, en el sentido del reloj", 12L, FogSections.area(loop))
            val x = FogSections.longitudeUnits(b)
            val y = FogSections.latitudeUnits(a)
            for (i in 0 until 6) {
                val n = (i + 1) % 6
                val turn = (loop[n * 2] - loop[i * 2]) * (y - loop[i * 2 + 1]) - (loop[n * 2 + 1] - loop[i * 2 + 1]) * (x - loop[i * 2])
                assertTrue("adentro: $turn", turn > -1e-6)
            }
        }
    }

    @Test fun caminarDerechoDestapaSeccionesPegadas() {
        val fog = FogSections()
        for (i in 0..100) fog.reveal(lat + i * 20 * metre, lon)
        // Dos kilómetros: entre cuatro y siete secciones, todas juntas.
        assertTrue("${fog.size}", fog.size in 4..7)
        assertEquals(1, fog.loops().size)
    }

    @Test fun unaRoscaTieneHuecoEIsla() {
        val fog = FogSections()
        fog.reveal(lat, lon, 1500.0)
        assertEquals(1, fog.loops().size)
        assertEquals(1f, fog.share(lat, lon, 1000.0), 0f)
        val before = fog.copy()
        fog.cover(lat, lon)
        assertEquals(2, fog.loops().size)
        assertEquals("la copia no cambió", fog.size + 1, before.size)
        assertEquals(setOf(true, false), fog.loops().map { FogSections.area(it) > 0 }.toSet())
        val json = org.json.JSONObject(fog.geoJson()).getJSONArray("features")
        val cover = json.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
        assertEquals("el mundo y la isla", 2, cover.length())
        assertEquals("el mundo tiene un hueco", 2, cover.getJSONArray(0).length())
        val ring = cover.getJSONArray(0).getJSONArray(1)
        assertEquals("el anillo cierra", ring.getJSONArray(0).toString(), ring.getJSONArray(ring.length() - 1).toString())
        fog.cover(lat, lon, 2500.0)
        assertEquals(0, fog.size)
        assertTrue(fog.loops().isEmpty())
    }

    @Test fun cualquierFormaSeCierra() {
        val random = java.util.Random(4)
        val fog = FogSections()
        repeat(600) { fog.reveal(lat + random.nextInt(150) * 0.001, lon + random.nextInt(150) * 0.001) }
        val loops = fog.loops()
        assertTrue(loops.size > 20)
        assertEquals("huecos menos islas da justo lo destapado", fog.size * 12L, loops.sumOf { FogSections.area(it) })
        val back = FogSections.fromJson(org.json.JSONObject(fog.toJson().toString()))
        assertEquals(fog.size, back.size)
        assertEquals(fog.area(), back.area(), 1e-9)
        assertEquals(fog.size * 12L, back.loops().sumOf { FogSections.area(it) })
    }

    @Test fun destapaLoQueSeVe() {
        val fog = FogSections()
        fog.fill(lat + 2000 * metre, lon, lat, lon + 0.03)
        assertEquals("2 por 2,7 km", 5.5, fog.area(), 1.0)
    }

    /** La 0.28 guardaba cuadritos del zoom 20 en bloques de 64 x 16. */
    @Test fun loDeAntesQuedaEnSecciones() {
        val span = 1 shl 20
        val x = ((lon + 180) / 360 * span).toInt()
        val y = row(lat, span)
        val blocks = HashMap<String, LongArray>()
        // Una franja de 4 cuadritos de ancho y 2 km de largo.
        for (i in 0 until 80) for (j in 0 until 4) blocks.getOrPut("${(x + i) shr 6}_${(y + j) shr 4}") { LongArray(16) }.let { it[(y + j) and 15] = it[(y + j) and 15] or (1L shl ((x + i) and 63)) }
        val old = org.json.JSONObject()
        blocks.forEach { (name, rows) -> old.put(name, java.util.Base64.getEncoder().withoutPadding().encodeToString(java.nio.ByteBuffer.allocate(128).apply { rows.forEach(::putLong) }.array())) }
        val fog = FogSections.fromCells(old)
        assertTrue("${fog.size}", fog.size in 4..10)
        assertEquals(1, fog.loops().size)
        assertEquals("el arranque de la franja quedó destapado", fog.size, fog.copy().apply { reveal(lat - 2 * 31 * metre, lon + 0.002) }.size)
    }

    private fun row(lat: Double, span: Int): Int {
        val s = Math.sin(Math.toRadians(lat))
        return ((0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)) * span).toInt()
    }

    @Test fun cadaPaletaTieneSusSonidos() {
        for (set in World.entries.map { SoundSet.of(it) } + SoundSet.entries) for (cue in Cue.entries)
            assertTrue(set.path(cue), java.io.File("src/main/assets/" + set.path(cue)).length() > 500)
    }

    @Test fun cuantoPaga() {
        assertEquals(0, Pay.explore(0))
        assertEquals(5, Pay.explore(1))
        assertEquals(30, Pay.explore(50))
    }

    @Test fun unaProvinciaEsRapida() {
        val fog = FogSections()
        fog.reveal(lat, lon, 60_000.0)
        val start = System.nanoTime()
        val size = fog.geoJson().length
        val saved = fog.toJson().toString().length
        val ms = (System.nanoTime() - start) / 1_000_000
        println("provincia: ${fog.size} secciones, $size letras, $saved guardadas, $ms ms")
        assertTrue("$ms ms", ms < 1500)
        assertTrue("$saved letras", saved < 100_000)
    }
}
