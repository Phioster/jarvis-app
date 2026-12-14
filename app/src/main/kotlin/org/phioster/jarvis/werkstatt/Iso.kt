package org.phioster.jarvis.werkstatt

enum class Part(val title: String) { BOHRUNG("Bohrung"), WELLE("Welle") }

const val ISO_MAX_MM = 400.0

fun partOf(cls: String) = if (cls[0].isUpperCase()) Part.BOHRUNG else Part.WELLE

private fun letterOf(cls: String) = cls.takeWhile { it.isLetter() }
private fun gradeOf(cls: String) = cls.dropWhile { it.isLetter() }.toInt()

fun isoClasses(part: Part): List<String> =
    Iso286Data.classes.keys.filter { partOf(it) == part }.sortedWith(compareBy({ letterOf(it).lowercase() }, { gradeOf(it) }))

// Limit deviations in mm, or null when the class is unknown or the size is outside 0 < n ≤ 400.
fun isoTolerance(cls: String, nominal: Double): Tolerance? {
    val (up, lo) = Iso286Data.classes[cls] ?: return null
    if (!(nominal > 0) || nominal > ISO_MAX_MM) return null
    val i = Iso286Data.bounds.indexOfFirst { nominal <= it }
    // + 0.0 turns a stored -0.0 into 0.0, so h6 reads 0 / −0,016 and compares equal
    return Tolerance(up[i] / 1000 + 0.0, lo[i] / 1000 + 0.0)
}

enum class FitKind(val title: String) { SPIEL("Spielpassung"), UEBERGANG("Übergangspassung"), UEBERMASS("Übermaßpassung") }

// Negative clearance is interference.
data class Fit(val hole: Tolerance, val shaft: Tolerance) {
    val maxClearance get() = hole.upper - shaft.lower
    val minClearance get() = hole.lower - shaft.upper
    val kind get() = when {
        minClearance >= 0 -> FitKind.SPIEL
        maxClearance <= 0 -> FitKind.UEBERMASS
        else -> FitKind.UEBERGANG
    }
}

fun isoFit(nominal: Double, hole: String, shaft: String): Fit? {
    val h = isoTolerance(hole, nominal) ?: return null
    val s = isoTolerance(shaft, nominal) ?: return null
    return Fit(h, s)
}
