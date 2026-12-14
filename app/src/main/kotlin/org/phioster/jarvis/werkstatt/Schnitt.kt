package org.phioster.jarvis.werkstatt

import kotlin.math.PI
import kotlin.math.sqrt

// Spindle speed in 1/min from cutting speed (m/min) and diameter (mm), and back.
fun rpm(vc: Double, d: Double) = vc * 1000.0 / (PI * d)
fun cuttingSpeed(n: Double, d: Double) = PI * d * n / 1000.0

// Feed rate in mm/min: per revolution for turning and drilling, per tooth times teeth for milling.
fun feedRate(fPerRev: Double, n: Double) = fPerRev * n
fun feedRateMill(fz: Double, teeth: Int, n: Double) = fz * teeth * n

// Machining time in minutes for a length at a feed rate, times the number of passes.
fun machiningMinutes(length: Double, vf: Double, passes: Int = 1) = length * passes / vf

// A speed limit (G96 with S max) caps n; the cutting speed actually reached then drops.
data class SpindleResult(val n: Double, val limited: Boolean, val vcReached: Double)
fun spindle(vc: Double, d: Double, nMax: Double?): SpindleResult {
    val n = rpm(vc, d)
    return if (nMax != null && nMax > 0 && n > nMax) SpindleResult(nMax, true, cuttingSpeed(nMax, d))
    else SpindleResult(n, false, vc)
}

// Theoretical roughness from the nose radius alone (no wiper, no wear): Rz = f²/(8r), Ra ≈ f²/(32r).
// f and r in mm, results in µm. Real surfaces come out rougher.
fun roughnessRz(f: Double, r: Double) = f * f / (8.0 * r) * 1000.0
fun roughnessRa(f: Double, r: Double) = f * f / (32.0 * r) * 1000.0
fun feedForRz(rz: Double, r: Double) = sqrt(8.0 * r * rz / 1000.0)
fun feedForRa(ra: Double, r: Double) = sqrt(32.0 * r * ra / 1000.0)

// ISO 1302 roughness grades N1..N12 by their Ra in µm.
val roughnessGrades = listOf(0.025, 0.05, 0.1, 0.2, 0.4, 0.8, 1.6, 3.2, 6.3, 12.5, 25.0, 50.0)
// The finest grade that still allows this Ra, e.g. Ra 0,7 → N6 (0,8).
fun gradeFor(ra: Double): Int? = roughnessGrades.indexOfFirst { ra <= it + 1e-9 }.takeIf { it >= 0 }?.plus(1)
