package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsoFestwerteTest {
    @Test fun h7Bei25() = assertEquals(Tolerance(0.021, 0.0), isoTolerance("H7", 25.0))
    @Test fun passungH7g6Bei25() {
        val f = isoFit(25.0, "H7", "g6")!!
        assertEquals(0.007, f.minClearance, 1e-9)
        assertEquals(0.041, f.maxClearance, 1e-9)
    }
    @Test fun ueber400GibtEsNichts() = assertNull(isoTolerance("H7", 450.0))
    @Test fun allgemeinMittelBei120() = assertEquals(0.3, linearTolerance(120.0, Klasse.M)!!, 1e-9)
}
