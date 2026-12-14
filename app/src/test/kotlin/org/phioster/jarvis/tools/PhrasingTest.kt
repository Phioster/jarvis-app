package org.phioster.jarvis.tools

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Feste Antworten sollen nicht jedes Mal gleich klingen. Der Zufall wird
 * hereingereicht, sonst waere „mehrere Varianten" gleichbedeutend mit
 * „unpruefbar".
 */
class PhrasingTest {

    @Test
    fun waehlt_aus_der_liste() {
        val p = Phrasing(Random(1))
        val varianten = listOf("A", "B", "C")
        repeat(20) { assertTrue(p.variante(varianten) in varianten) }
    }

    @Test
    fun derselbe_startwert_liefert_dieselbe_folge() {
        val varianten = listOf("A", "B", "C")
        val erste = List(10) { Phrasing(Random(42)).variante(varianten) }
        val zweite = List(10) { Phrasing(Random(42)).variante(varianten) }
        assertEquals(erste, zweite)
    }

    @Test
    fun eine_einzige_variante_ist_erlaubt() {
        assertEquals("Nur die", Phrasing(Random(7)).variante(listOf("Nur die")))
    }

    /**
     * Die anderen drei Tests wuerden auch eine Attrappe durchwinken, die stur
     * varianten[0] zurueckgibt und den Zufall gar nicht anfasst: waehlt_aus_der_liste
     * prueft nur Mitgliedschaft, derselbe_startwert prueft Gleichheit (eine Konstante
     * erfuellt das trivial, und die Startwerte werden nicht genutzed), eine_einzige
     * besteht bei jeder Umsetzung. Nur dieser Test zeigt, dass wirklich variiert wird.
     * Die festen Startwerte (1 bis 30) machen es vorhersagbar: entweder faellt er
     * immer oder nie, nie wackelt er bei Lauf zu Lauf.
     */
    @Test
    fun ueber_mehrere_startwerte_kommt_nicht_immer_dasselbe() {
        val varianten = listOf("A", "B", "C")
        val ergebnisse = (1..30).map { Phrasing(Random(it)).variante(varianten) }.toSet()
        assertTrue(ergebnisse.size > 1, "Es kam immer dieselbe Variante: $ergebnisse")
    }
}
