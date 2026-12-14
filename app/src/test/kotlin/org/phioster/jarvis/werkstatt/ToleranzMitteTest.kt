package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Wunsch des Nutzers (14.12.2026): Zeichnungsmasse mit einseitiger Toleranz --
 * beide Abmasse im Minus oder beide im Plus -- auf die Mitte umrechnen.
 */
class ToleranzMitteTest {

    @Test fun beideAbmasseImMinus() = assertEquals(
        "25,4 minus 0,02 und minus 0,05: Mitte 25,365, plus/minus 0,015 Millimeter. Kleinstmaß 25,35, Größtmaß 25,38.",
        mitteSatz("25,4", "-0,02", "-0,05"),
    )

    @Test fun beideAbmasseImPlus() = assertEquals(
        "12,7 plus 0,1 und plus 0,05: Mitte 12,775, plus/minus 0,025 Millimeter. Kleinstmaß 12,75, Größtmaß 12,8.",
        mitteSatz("12,7", "+0,1", "+0,05"),
    )

    @Test fun reihenfolgeDerAbmasseIstEgal() =
        assertEquals(mitteSatz("25,4", "-0,02", "-0,05"), mitteSatz("25,4", "-0,05", "-0,02"))

    @Test fun plusUndNull() = assertEquals(
        "30 plus 0,021 und 0: Mitte 30,0105, plus/minus 0,0105 Millimeter. Kleinstmaß 30, Größtmaß 30,021.",
        mitteSatz("30", "0,021", "0"),
    )

    @Test fun nichtsWirdGerundet() = assertEquals(
        "10 plus 0,005 und minus 0,002: Mitte 10,0015, plus/minus 0,0035 Millimeter. Kleinstmaß 9,998, Größtmaß 10,005.",
        mitteSatz("10", "0.005", "-0.002"),
    )

    @Test fun gesprocheneVorzeichen() =
        assertEquals(mitteSatz("25,4", "-0,02", "-0,05"), mitteSatz("25,4 mm", "minus 0,02", "−0,05"))

    @Test fun unbrauchbaresWirdEinSatz() {
        assertEquals("Das Nennmaß abc verstehe ich nicht.", mitteSatz("abc", "0,1", "0"))
        assertEquals("Das Abmaß viel verstehe ich nicht.", mitteSatz("10", "viel", "0"))
        assertEquals("Beide Abmaße sind gleich, da gibt es keine Mitte.", mitteSatz("10", "0,1", "0,1"))
    }
}
