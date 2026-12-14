package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchnittTest {
    @Test fun speedAndRpm() {
        assertEquals(1591.5, rpm(200.0, 40.0), 0.1)
        assertEquals(200.0, cuttingSpeed(rpm(200.0, 40.0), 40.0), 1e-9)
    }

    @Test fun feedAndTime() {
        assertEquals(318.3, feedRate(0.2, 1591.5), 0.01)
        assertEquals(1440.0, feedRateMill(0.06, 4, 6000.0), 1e-9)
        assertEquals(0.5, machiningMinutes(100.0, 200.0), 1e-9)
        assertEquals(1.5, machiningMinutes(100.0, 200.0, 3), 1e-9)
    }

    @Test fun speedLimit() {
        val small = spindle(250.0, 5.0, 4000.0)
        assertTrue(small.limited); assertEquals(4000.0, small.n, 0.0); assertEquals(62.83, small.vcReached, 0.01)
        assertFalse(spindle(250.0, 50.0, 4000.0).limited)
        assertFalse(spindle(250.0, 5.0, null).limited)
    }

    @Test fun roughness() {
        assertEquals(6.25, roughnessRz(0.2, 0.8), 1e-9)
        assertEquals(1.5625, roughnessRa(0.2, 0.8), 1e-9)
        assertEquals(0.2, feedForRz(6.25, 0.8), 1e-9)
        assertEquals(0.2, feedForRa(1.5625, 0.8), 1e-9)
    }

    @Test fun grades() {
        assertEquals(6, gradeFor(0.8))
        assertEquals(6, gradeFor(0.7))
        assertEquals(7, gradeFor(1.5625))
        assertEquals(1, gradeFor(0.01))
        assertNull(gradeFor(60.0))
    }
}
