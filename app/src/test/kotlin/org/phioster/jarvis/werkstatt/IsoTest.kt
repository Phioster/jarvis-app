package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IsoTest {
    private val eps = 1e-9
    private fun tol(c: String, n: Double) = isoTolerance(c, n)!!

    @Test fun wellKnownValues() {
        assertEquals(Tolerance(0.021, 0.0), tol("H7", 25.0))
        assertEquals(Tolerance(-0.007, -0.020), tol("g6", 25.0))
        assertEquals(Tolerance(0.015, 0.002), tol("k6", 25.0))
        assertEquals(Tolerance(0.006, -0.015), tol("K7", 25.0))
        assertEquals(Tolerance(-0.014, -0.035), tol("P7", 25.0))
        assertEquals(Tolerance(0.0, -0.016), tol("h6", 40.0))
    }

    @Test fun correctedCellsCarryTheRightValues() {
        assertEquals(Tolerance(-0.043, -0.068), tol("f6", 150.0))
        assertEquals(Tolerance(0.002, -0.007), tol("K6", 8.0))
        assertEquals(Tolerance(0.182, 0.125), tol("E7", 360.0))
        // the standard's own special case, not a typo
        assertEquals(Tolerance(-0.009, -0.041), tol("M6", 300.0))
    }

    @Test fun jsKeepsHalfMicrons() {
        val t = tol("js7", 25.0)
        assertEquals(0.0105, t.upper, eps)
        assertEquals(-0.0105, t.lower, eps)
    }

    @Test fun rangeBoundsAreUpperInclusive() {
        assertEquals(Tolerance(0.010, 0.0), tol("H7", 3.0))
        assertEquals(Tolerance(0.012, 0.0), tol("H7", 3.001))
        assertEquals(Tolerance(0.021, 0.0), tol("H7", 30.0))
        assertEquals(Tolerance(0.025, 0.0), tol("H7", 30.5))
        assertEquals(Tolerance(0.057, 0.0), tol("H7", 400.0))
    }

    @Test fun outsideTheTableGivesNothing() {
        assertNull(isoTolerance("H7", 0.0))
        assertNull(isoTolerance("H7", 400.01))
        assertNull(isoTolerance("X9", 25.0))
    }

    @Test fun everyClassHasOrderedLimits() {
        for (c in isoClasses(Part.BOHRUNG) + isoClasses(Part.WELLE)) for (n in listOf(1.0, 5.0, 25.0, 100.0, 390.0)) {
            val t = tol(c, n)
            assertTrue("$c @ $n", t.upper > t.lower)
        }
    }

    @Test fun classesAreSplitAndSorted() {
        val holes = isoClasses(Part.BOHRUNG)
        val shafts = isoClasses(Part.WELLE)
        assertEquals(37, holes.size)
        assertEquals(37, shafts.size)
        assertTrue(holes.all { it[0].isUpperCase() })
        assertTrue(holes.indexOf("H6") < holes.indexOf("H7") && holes.indexOf("H9") < holes.indexOf("H10"))
        assertEquals(Part.WELLE, partOf("js6"))
    }

    @Test fun fitKinds() {
        val clearance = isoFit(25.0, "H7", "g6")!!
        assertEquals(0.041, clearance.maxClearance, eps)
        assertEquals(0.007, clearance.minClearance, eps)
        assertEquals(FitKind.SPIEL, clearance.kind)
        assertEquals(FitKind.UEBERGANG, isoFit(25.0, "H7", "k6")!!.kind)
        val press = isoFit(25.0, "H7", "p6")!!
        assertEquals(FitKind.UEBERMASS, press.kind)
        assertEquals(-0.035, press.minClearance, eps)
    }
}
