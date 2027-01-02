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
}
