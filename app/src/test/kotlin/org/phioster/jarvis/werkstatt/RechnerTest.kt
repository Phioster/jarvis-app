package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RechnerTest {
    private fun r(a: String): String = when (val e = rechne(a)) {
        is Rechnung.Wert -> zahlText(e.zahl)
        is Rechnung.Fehler -> "FEHLER: ${e.satz}"
    }

    @Test fun dezimalGenau() {
        assertEquals("0,3", r("0,1 + 0,2"))
        assertEquals("40", r("12,5 * 3,2"))
        assertEquals("21", r("(25,021 - 25) * 1000"))
        assertEquals("2,5", r("10 / 4"))
        assertEquals("0,3333", r("1 / 3"))
    }

    @Test fun punktVorStrichUndKlammern() {
        assertEquals("14", r("2 + 3 * 4"))
        assertEquals("20", r("(2 + 3) * 4"))
        assertEquals("-6", r("-2 * 3"))
        assertEquals("5", r("2 - -3"))
    }

    @Test fun potenzWurzelWinkelPi() {
        assertEquals("1024", r("2^10"))
        assertEquals("512", r("2^3^2"))
        assertEquals("1,4142", r("wurzel(2)"))
        assertEquals("1,4142", r("2^0,5"))
        assertEquals("0,5", r("sin(30)"))
        assertEquals("0,5", r("cos(60)"))
        assertEquals("1", r("tan(45)"))
        assertEquals("62,8319", r("pi * 20"))
    }

    @Test fun gesprocheneUndAndereZeichen() {
        assertEquals("40", r("12,5 mal 3,2"))
        assertEquals("40", r("12,5 x 3,2"))
        assertEquals("40", r("12,5 × 3,2"))
        assertEquals("2,5", r("10 durch 4"))
        assertEquals("2,5", r("10 : 4"))
        assertEquals("2,5", r("10 ÷ 4"))
        assertEquals("7", r("3 plus 4"))
        assertEquals("-1", r("3 minus 4"))
        assertEquals("40", r("12.5 * 3.2"))
    }

    @Test fun fehlerWerdenSaetze() {
        assertEquals("FEHLER: Durch null kann ich nicht teilen.", r("5 / 0"))
        assertEquals("FEHLER: Den Ausdruck verstehe ich nicht.", r("(2 + 3"))
        assertEquals("FEHLER: Den Ausdruck verstehe ich nicht.", r("2 +* 3"))
        assertEquals("FEHLER: Den Ausdruck verstehe ich nicht.", r(""))
        assertEquals("FEHLER: Den Ausdruck verstehe ich nicht.", r("1.000,5 + 1"))
        assertTrue(r("wurzel(-4)").startsWith("FEHLER"))
        assertTrue(r("tan(90)").startsWith("FEHLER"))
        assertTrue(r("10^1000000").startsWith("FEHLER"))
    }

    @Test fun zahlTextRundetUndKuerzt() {
        assertEquals("0", zahlText(java.math.BigDecimal("-0.00001")))
        assertEquals("25,021", zahlText(java.math.BigDecimal("25.0210")))
        assertEquals("1,2346", zahlText(java.math.BigDecimal("1.23455")))
        assertEquals("1000000", zahlText(java.math.BigDecimal("1E+6")))
    }
}
