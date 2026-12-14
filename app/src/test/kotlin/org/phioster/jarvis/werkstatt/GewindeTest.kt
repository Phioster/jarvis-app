package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GewindeTest {
    private fun m(name: String) = ThreadData.metric.first { it.name == name }

    @Test fun m10KnownLimits() {
        val t = m("M10")
        assertEquals(1.5, t.pitch, 0.0)
        assertEquals(9.026, t.int[2], 0.0)
        assertEquals(9.206, t.int[3], 0.0)
        assertEquals(8.376, t.int[0], 0.0)
        assertEquals(8.676, t.int[1], 0.0)
        assertEquals(8.994, t.ext[2], 0.0)
        assertEquals(8.862, t.ext[3], 0.0)
    }

    @Test fun cuttingDrills() {
        assertEquals(8.5, m("M10").cutDrill, 0.0)
        assertEquals(10.2, m("M12").cutDrill, 0.0)
        assertEquals(6.8, m("M8").cutDrill, 0.0)
        assertEquals(2.05, m("M2,5").cutDrill, 0.0)
        assertEquals(8.8, m("M10×1,25").cutDrill, 0.0)
    }

    @Test fun everyCuttingDrillLandsInsideTheMinorDiameterTolerance() {
        for (t in ThreadData.metric) assertTrue(t.name, t.cutDrill >= t.int[0] - 1e-9 && t.cutDrill <= t.int[1] + 1e-9)
    }

    @Test fun limitsAreOrdered() {
        for (t in ThreadData.metric) {
            assertTrue(t.name, t.ext[0] > t.ext[1] && t.ext[2] > t.ext[3] && t.ext[0] > t.ext[2])
            assertTrue(t.name, t.int[1] > t.int[0] && t.int[3] > t.int[2] && t.int[2] > t.int[1])
            // 6g has its clearance below the basic size, so external never reaches internal
            assertTrue(t.name, t.ext[2] < t.int[2])
        }
    }

    @Test fun bigSizesUpToM60() {
        val t = m("M48")
        assertEquals(5.0, t.pitch, 0.0)
        assertEquals(44.681, t.ext[2], 0.0); assertEquals(44.431, t.ext[3], 0.0)
        assertEquals(42.587, t.int[0], 0.0); assertEquals(43.297, t.int[1], 0.0)
        assertTrue(m("M60").coarse)
        assertTrue(metricThreads(false).any { it.name == "M60×4" })
    }

    @Test fun coarseAndFineSeries() {
        assertTrue(metricThreads(true).any { it.name == "M6" })
        assertTrue(metricThreads(false).any { it.name == "M10×1" })
        assertEquals("M12×1,5", metricThreads(false).first { it.d == 12.0 && it.pitch == 1.5 }.name)
    }

    @Test fun basicProfile() {
        val b = basicThread(10.0, 1.5)
        assertEquals(9.026, b.d2, 0.001)
        assertEquals(8.376, b.d1, 0.001)
        assertEquals(8.160, b.d3, 0.001)
    }
}
