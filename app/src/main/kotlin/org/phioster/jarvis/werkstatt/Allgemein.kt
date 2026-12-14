package org.phioster.jarvis.werkstatt

// ISO 2768-1 general tolerances.
enum class Klasse(val code: String, val title: String) { F("f", "fein"), M("m", "mittel"), C("c", "grob"), V("v", "sehr grob") }

// Range upper bounds (inclusive) and ± per class; null where the standard defines nothing.
private val LINEAR_BOUNDS = doubleArrayOf(3.0, 6.0, 30.0, 120.0, 400.0, 1000.0, 2000.0, 4000.0)
private val LINEAR = mapOf(
    Klasse.F to arrayOf(0.05, 0.05, 0.1, 0.15, 0.2, 0.3, 0.5, null),
    Klasse.M to arrayOf(0.1, 0.1, 0.2, 0.3, 0.5, 0.8, 1.2, 2.0),
    Klasse.C to arrayOf(0.2, 0.3, 0.5, 0.8, 1.2, 2.0, 3.0, 4.0),
    Klasse.V to arrayOf(null, 0.5, 1.0, 1.5, 2.5, 4.0, 6.0, 8.0),
)
private val RADIUS = mapOf(
    Klasse.F to doubleArrayOf(0.2, 0.5, 1.0), Klasse.M to doubleArrayOf(0.2, 0.5, 1.0),
    Klasse.C to doubleArrayOf(0.4, 1.0, 2.0), Klasse.V to doubleArrayOf(0.4, 1.0, 2.0),
)
private val ANGLE_BOUNDS = doubleArrayOf(10.0, 50.0, 120.0, 400.0)
private val ANGLE_MIN = mapOf(
    Klasse.F to intArrayOf(60, 30, 20, 10, 5), Klasse.M to intArrayOf(60, 30, 20, 10, 5),
    Klasse.C to intArrayOf(90, 60, 30, 15, 10), Klasse.V to intArrayOf(180, 120, 60, 30, 20),
)

const val GENERAL_MIN_MM = 0.5

fun linearTolerance(nominal: Double, k: Klasse): Double? {
    if (nominal < GENERAL_MIN_MM) return null
    val i = LINEAR_BOUNDS.indexOfFirst { nominal <= it }
    return if (i < 0) null else LINEAR.getValue(k)[i]
}

fun radiusTolerance(nominal: Double, k: Klasse): Double? {
    if (nominal < GENERAL_MIN_MM) return null
    val i = when { nominal <= 3.0 -> 0; nominal <= 6.0 -> 1; else -> 2 }
    return RADIUS.getValue(k)[i]
}

// By the length of the shorter leg of the angle.
fun angleToleranceMinutes(leg: Double, k: Klasse): Int {
    val i = ANGLE_BOUNDS.indexOfFirst { leg <= it }.let { if (it < 0) ANGLE_BOUNDS.size else it }
    return ANGLE_MIN.getValue(k)[i]
}

fun angleLabel(minutes: Int): String {
    val d = minutes / 60
    val m = minutes % 60
    return if (m == 0) "±$d°" else "±$d°$m'"
}
