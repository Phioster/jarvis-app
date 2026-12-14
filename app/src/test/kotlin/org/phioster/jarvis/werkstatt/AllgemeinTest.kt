package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AllgemeinTest {
    @Test fun linear() {
        assertEquals(0.1, linearTolerance(2.0, Klasse.M)!!, 0.0)
        assertEquals(0.2, linearTolerance(30.0, Klasse.M)!!, 0.0)
        assertEquals(0.3, linearTolerance(30.1, Klasse.M)!!, 0.0)
        assertEquals(0.15, linearTolerance(100.0, Klasse.F)!!, 0.0)
        assertEquals(8.0, linearTolerance(4000.0, Klasse.V)!!, 0.0)
        assertNull(linearTolerance(2.0, Klasse.V))
        assertNull(linearTolerance(2500.0, Klasse.F))
        assertNull(linearTolerance(0.4, Klasse.M))
        assertNull(linearTolerance(4001.0, Klasse.M))
    }

    @Test fun radiiAndChamfers() {
        assertEquals(0.2, radiusTolerance(1.0, Klasse.M)!!, 0.0)
        assertEquals(1.0, radiusTolerance(6.0, Klasse.C)!!, 0.0)
        assertEquals(2.0, radiusTolerance(50.0, Klasse.V)!!, 0.0)
        assertNull(radiusTolerance(0.3, Klasse.M))
    }

    @Test fun angles() {
        assertEquals(60, angleToleranceMinutes(10.0, Klasse.M))
        assertEquals(30, angleToleranceMinutes(10.5, Klasse.M))
        assertEquals(15, angleToleranceMinutes(200.0, Klasse.C))
        assertEquals(20, angleToleranceMinutes(1000.0, Klasse.V))
        assertEquals("±1°30'", angleLabel(90))
        assertEquals("±0°5'", angleLabel(5))
        assertEquals("±3°", angleLabel(180))
    }
}
