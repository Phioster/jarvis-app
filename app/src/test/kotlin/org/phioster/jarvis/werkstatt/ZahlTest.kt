package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZahlTest {
    private val eps = 1e-9

    @Test fun parsesCommaAndPoint() {
        assertEquals(12.5, parseNumber("12,5")!!, eps)
        assertEquals(12.5, parseNumber(" 12.5 ")!!, eps)
        assertEquals(0.05, parseNumber(",05")!!, eps)
        assertNull(parseNumber(""))
        assertNull(parseNumber("abc"))
        assertNull(parseNumber("1,2,3"))
    }

    @Test fun formatsGermanWithFixedDecimals() {
        assertEquals("40,240", fmt(40.24, 3))
        assertEquals("1,2310", fmt(1.231, 4))
        assertEquals("+0,050", fmtDev(0.05, 3))
        assertEquals("−0,020", fmtDev(-0.02, 3))
        assertEquals("0,000", fmtDev(0.0, 3))
    }

    @Test fun negativeZeroNeverShowsAMinus() {
        assertEquals("0,000", fmt(-0.0000001, 3))
    }
}
