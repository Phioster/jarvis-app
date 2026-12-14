package org.phioster.jarvis.brain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SentenceSplitterTest {

    private fun alles(text: String): List<String> {
        val s = SentenceSplitter()
        val out = s.push(text).toMutableList()
        s.flush()?.let { out += it }
        return out
    }

    @Test
    fun einzelner_satz() {
        assertEquals(listOf("Hallo."), alles("Hallo."))
    }

    @Test
    fun zwei_saetze() {
        assertEquals(listOf("Eins.", "Zwei."), alles("Eins. Zwei."))
    }

    @Test
    fun frage_und_ausruf() {
        assertEquals(listOf("Echt?", "Klar!"), alles("Echt? Klar!"))
    }

    @Test
    fun abkuerzung_mit_punkt_trennt_nicht() {
        assertEquals(listOf("Das ist Dr. Müller."), alles("Das ist Dr. Müller."))
    }

    @Test
    fun einzelbuchstabe_trennt_nicht() {
        assertEquals(listOf("Es kostet z. B. drei Euro."), alles("Es kostet z. B. drei Euro."))
    }

    @Test
    fun dezimalzahl_trennt_nicht() {
        assertEquals(listOf("Pi ist 3.14 ungefähr."), alles("Pi ist 3.14 ungefähr."))
    }

    @Test
    fun uhrzeit_mit_punkt_trennt_nicht() {
        assertEquals(listOf("Um 17.30 Uhr."), alles("Um 17.30 Uhr."))
    }

    @Test
    fun usw_trennt_nicht() {
        assertEquals(listOf("Äpfel, Birnen usw. sind da."), alles("Äpfel, Birnen usw. sind da."))
    }

    @Test
    fun stueckweise_eingabe_ergibt_ganze_saetze() {
        val s = SentenceSplitter()
        assertEquals(emptyList(), s.push("Hal"))
        assertEquals(emptyList(), s.push("lo."))
        assertEquals(listOf("Hallo."), s.push(" Wie"))
        assertEquals("Wie", s.flush())
    }

    @Test
    fun satz_ohne_nachfolgendes_zeichen_wartet_bis_flush() {
        val s = SentenceSplitter()
        assertEquals(emptyList(), s.push("Fertig."))
        assertEquals("Fertig.", s.flush())
    }

    @Test
    fun notabtrennung_bei_sehr_langem_text() {
        val s = SentenceSplitter(maxChars = 30)
        val lang = "eins zwei drei vier fünf sechs sieben acht neun zehn"
        val raus = s.push(lang)
        assertEquals(1, raus.size)
        assert(raus[0].length <= 30) { "zu lang: ${raus[0]}" }
    }

    @Test
    fun flush_auf_leerem_puffer_gibt_null() {
        assertNull(SentenceSplitter().flush())
    }

    @Test
    fun mehrfache_leerzeichen_werden_getrimmt() {
        assertEquals(listOf("Eins.", "Zwei."), alles("Eins.   Zwei."))
    }

    @Test
    fun ordnungszahl_im_datum_trennt_nicht() {
        assertEquals(listOf("Wir treffen uns am 12. August."), alles("Wir treffen uns am 12. August."))
    }

    @Test
    fun jahreszahl_vor_punkt_trennt_nicht() {
        assertEquals(listOf("Das war 1990. Danach kam die Wende."), alles("Das war 1990. Danach kam die Wende."))
    }

    @Test
    fun erster_abschnitt_wird_bei_ersteMaxChars_getrennt_statt_erst_bei_maxChars() {
        val s = SentenceSplitter()
        // 179 Zeichen ohne jedes Satzzeichen -- die Notabtrennung muss also
        // greifen, und zwar bei ersteMaxChars (60), nicht erst bei maxChars (180).
        val lang = "alpha ".repeat(30).trim()
        val raus = s.push(lang)
        assertEquals(1, raus.size)
        assert(raus[0].length <= 60) { "erster Abschnitt zu lang (${raus[0].length} Zeichen): ${raus[0]}" }
    }

    @Test
    fun nach_erstem_abschnitt_gilt_wieder_die_groessere_grenze() {
        val s = SentenceSplitter()
        s.push("alpha ".repeat(30).trim()) // verbraucht den ersten (kurzen) Abschnitt
        val raus = s.push("beta ".repeat(40).trim()) // treibt weit ueber 180 Zeichen, weiterhin ohne Satzzeichen
        assertEquals(1, raus.size)
        assert(raus[0].length > 60) { "zweiter Abschnitt faelschlich bei ersteMaxChars gekappt: ${raus[0].length} Zeichen" }
        assert(raus[0].length <= 180) { "zweiter Abschnitt ueber maxChars: ${raus[0].length} Zeichen" }
    }

    @Test
    fun kurzer_erster_satz_mit_satzzeichen_bleibt_unveraendert() {
        val satz = "Das ist ein kurzer erster Satz mit Punkt."
        assertEquals(listOf(satz), alles(satz))
    }
}
