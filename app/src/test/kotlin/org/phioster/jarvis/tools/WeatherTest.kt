package org.phioster.jarvis.tools

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeatherTest {

    private val antwort = """
        {"latitude":51.5,"longitude":7.2,
         "current":{"time":"2026-08-22T18:00","temperature_2m":18.4,"weather_code":3},
         "daily":{"time":["2026-08-22","2026-08-23"],
                  "weather_code":[3,61],
                  "temperature_2m_max":[22.3,19.8],
                  "temperature_2m_min":[14.1,12.6]}}
    """.trimIndent()

    @Test
    fun zerlegt_die_antwort_von_open_meteo() {
        val w = zerlegeWetter(antwort)
        assertEquals(18, w.jetztGrad)
        assertEquals(3, w.code)
        assertEquals(22, w.maxGrad)
        assertEquals(14, w.minGrad)
        assertEquals(61, w.codeMorgen)
        assertEquals(20, w.maxMorgen)
        assertEquals(13, w.minMorgen)
    }

    @Test
    fun die_url_enthaelt_die_koordinaten() {
        val url = wetterUrl(51.5, 7.2)
        assertTrue(url.contains("latitude=51.5"))
        assertTrue(url.contains("longitude=7.2"))
        assertTrue(url.contains("timezone=auto"))
    }

    @Test
    fun geocode_liefert_koordinaten_oder_nichts() {
        val treffer = """{"results":[{"name":"Hamburg","latitude":53.55,"longitude":9.99}]}"""
        assertEquals(53.55 to 9.99, zerlegeGeocode(treffer))
        assertNull(zerlegeGeocode("""{"generationtime_ms":0.2}"""))
    }

    @Test
    fun wettercodes_werden_zu_woertern() {
        assertEquals("bedeckt", wetterWort(3))
        assertEquals("Regen", wetterWort(63))
        assertEquals("wechselhaft", wetterWort(999))
    }

    @Test
    fun der_satz_nennt_ort_und_gradzahlen() {
        val w = zerlegeWetter(antwort)
        val heute = wetterSatz("Hamburg", "heute", w, Phrasing(Random(1)))
        assertTrue(heute.contains("Hamburg"), heute)
        assertTrue(heute.contains("18"), heute)

        val morgen = wetterSatz("Hamburg", "morgen", w, Phrasing(Random(1)))
        assertTrue(morgen.contains("20"), morgen)
        assertTrue(morgen.contains("Regen"), morgen)
    }
}
