package com.pronectis.mapavivo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class WeatherTest {
    private val start = LocalDateTime.parse("2027-01-02T12:00").toEpochSecond(ZoneOffset.ofHours(-3)) * 1000
    private val minute = 60_000L

    private fun sample() = JSONObject("""{"utc_offset_seconds":-10800,
        "current":{"time":"2027-01-02T12:15","interval":900,"temperature_2m":27.6,"apparent_temperature":29.4,"relative_humidity_2m":61,"is_day":1,"weather_code":3,"wind_speed_10m":14.2},
        "hourly":{"time":["2027-01-02T12:00","2027-01-02T13:00","2027-01-02T14:00","2027-01-02T15:00"],"temperature_2m":[27.5,28.4,-0.4,null],"weather_code":[3,61,95,null],"precipitation_probability":[5,40,null,null],"is_day":[1,1,0,1]},
        "daily":{"time":["2027-01-02","2027-01-03"],"weather_code":[95,0],"temperature_2m_max":[30.1,31.0],"temperature_2m_min":[19.2,18.6],"precipitation_probability_max":[80,null]}}""")

    @Test fun leeLaRespuesta() {
        val f = Forecast.fromJson(JSONObject(Forecast(start + 20 * minute, -34.6, -58.38, sample()).toJson().toString()))
        assertEquals(29, f.feels)
        assertEquals("la hora sin datos no va", 3, f.hours.size)
        assertEquals(start, f.hours[0].at)
        assertEquals(0, f.hours[2].temp)
        assertEquals("sin dato de lluvia", 0, f.hours[2].rain)
        assertEquals(listOf(30 to 19, 31 to 19), f.days.map { it.max to it.min })
        assertEquals(Sky.TORMENTA, f.days[0].sky)
        assertEquals(2, f.next(start + 70 * minute, 24).size)
    }

    @Test fun sinInternetUsaLoEsperadoYDespuesNada() {
        val f = Forecast(start + 20 * minute, -34.6, -58.38, sample())
        assertEquals(28, f.now(start + 25 * minute)!!.temp)
        assertEquals(Sky.NUBLADO, f.now(start + 25 * minute)!!.sky)
        val later = f.now(start + 130 * minute)!!
        assertEquals("a las 14:10, lo esperado para las 14", Sky.TORMENTA, later.sky)
        assertEquals(false, later.day)
        assertNull("sin más horas, nada", f.now(start + 300 * minute))
        assertNull("con el reloj atrasado, nada", f.now(start - 60 * minute))
    }

    @Test fun cadaCodigoTieneCielo() {
        val rain = setOf(Sky.LLOVIZNA, Sky.LLUVIA, Sky.NIEVE, Sky.TORMENTA)
        for (code in listOf(0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99))
            assertEquals("$code", Sky.of(code) in rain, Sky.amount(code) > 0)
        assertTrue(Sky.amount(65) > Sky.amount(51))
    }

    @Test fun lluviaSoloSiSeConfirma() {
        assertEquals("un modelo de cuatro no alcanza", 2, RainCheck.settle(95, 1.2, 40.0, listOf(1.2, 0.0, 0.0, 0.0)))
        assertEquals("empate: no llueve", 3, RainCheck.settle(61, 1.2, 90.0, listOf(1.2, 0.5, 0.0, 0.0)))
        assertEquals(95, RainCheck.settle(95, 0.0, 90.0, listOf(1.2, 0.5, 0.3, 0.0)))
        assertEquals("sin modelos manda el agua", 1, RainCheck.settle(95, 0.0, 10.0, emptyList()))
        assertEquals(61, RainCheck.settle(61, 0.4, 90.0, listOf(0.0)))
        assertEquals("sin ningún dato queda lo que dice", 61, RainCheck.settle(61, null, null, emptyList()))
        assertEquals("lo seco no se toca", 45, RainCheck.settle(45, 2.0, 90.0, listOf(1.0, 1.0)))
    }

    @Test fun modelosQueFaltanNoCuentan() {
        val answer = JSONObject("""{"current":{"precipitation_ecmwf_ifs025":0.3,"precipitation_ncep_gfs_seamless":null,"precipitation_icon_seamless":0}}""")
        assertEquals(listOf(0.3, 0.0), RainCheck.read(answer))
        assertEquals(emptyList<Double>(), RainCheck.read(JSONObject("{}")))
        val f = Forecast(start, -34.6, -58.38, sample().apply { getJSONObject("current").put("weather_code", 95).put("precipitation", 0.0).put("cloud_cover", 50) })
        assertEquals(Sky.ALGO_NUBLADO, f.now(start + minute)!!.sky)
    }

    @Test fun cadaCieloTieneSuCodigo() { for (sky in Sky.entries) assertEquals(sky, Sky.of(sky.code)) }

    @Test fun colorDelRelojIdaYVuelta() {
        assertEquals("#0A1B2C", ClockPart.write(0xFF0A1B2C.toInt()))
        assertEquals(0xFF0A1B2C.toInt(), ClockPart.parse("#0A1B2C"))
        for (bad in listOf("", "#12", "#GGGGGG", "#-12345", "NINGUNO", "0A1B2C7")) assertNull(bad, ClockPart.parse(bad))
    }
}
