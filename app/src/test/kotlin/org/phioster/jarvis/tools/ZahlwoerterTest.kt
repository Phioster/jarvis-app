package org.phioster.jarvis.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Die Spracherkennung liefert Zahlen mal als Ziffer, mal als Wort -- „10 Minuten"
 * und „zehn Minuten" sind derselbe Wunsch. Ohne beides greift der Timer bei jedem
 * zweiten Versuch nicht.
 */
class ZahlwoerterTest {

    @Test
    fun ziffern_mit_einheit() {
        assertEquals(600, dauerInSekunden("Timer 10 Minuten"))
        assertEquals(45, dauerInSekunden("stell einen Timer auf 45 Sekunden"))
        assertEquals(7200, dauerInSekunden("Timer 2 Stunden"))
    }

    @Test
    fun zahlwoerter_mit_einheit() {
        assertEquals(600, dauerInSekunden("Timer zehn Minuten"))
        assertEquals(60, dauerInSekunden("Timer eine Minute"))
        assertEquals(1500, dauerInSekunden("Timer fuenfundzwanzig Minuten"))
        assertEquals(2700, dauerInSekunden("Timer fünfundvierzig Minuten"))
    }

    @Test
    fun ohne_einheit_keine_dauer() {
        assertNull(dauerInSekunden("Timer"))
        assertNull(dauerInSekunden("zehn"))
        assertNull(dauerInSekunden("Wie spaet ist es?"))
    }

    @Test
    fun zwei_angaben_entscheidet_nicht_das_muster() {
        // Frueher gewann die erste. Bei „1 Stunde 30 Minuten" waere das falsch,
        // deshalb geht ein Satz mit zwei Dauern jetzt ans Modell.
        assertNull(dauerInSekunden("Timer fünf Minuten, nicht zehn Minuten"))
    }

    @Test
    fun einheiten_greifen_nicht_als_wortanfang() {
        assertNull(dauerInSekunden("Fahr nicht schneller als fünfzig Stundenkilometer"))
        assertNull(dauerInSekunden("Er zahlt zehn Stundenlohn"))
        assertNull(dauerInSekunden("Timer zehn Minutenlang stellen"))
    }

    @Test
    fun lange_ziffernfolgen_werden_nicht_gekuerzt() {
        assertEquals(60000, dauerInSekunden("Timer 1000 Minuten"))
        assertEquals(3600, dauerInSekunden("Timer 3600 Sekunden"))
        assertNull(dauerInSekunden("Timer 12345678 Minuten"))
    }

    @Test
    fun sekunden_werden_zu_sprechbaren_dauern() {
        assertEquals("10 Minuten", dauerInWorten(600))
        assertEquals("eine Minute", dauerInWorten(60))
        assertEquals("2 Stunden", dauerInWorten(7200))
        assertEquals("45 Sekunden", dauerInWorten(45))
        assertEquals("eine Sekunde", dauerInWorten(1))
    }

    @Test
    fun kommazahl_ist_keine_ganze_dauer() {
        assertNull(dauerInSekunden("timer 1,5 stunden"))
        assertNull(dauerInSekunden("timer 2.5 minuten"))
    }

    @Test
    fun zwei_dauern_sind_nicht_eindeutig() {
        assertNull(dauerInSekunden("timer 1 stunde 30 minuten"))
    }
}
