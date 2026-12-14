package org.phioster.jarvis.werkstatt

// ext: d max, d min, d2 max, d2 min, d1 max, d3 min (6g). int: D1 min, D1 max, D2 min, D2 max, D min, D max (6H).
class MetricThread(
    val d: Double, val pitch: Double, val coarse: Boolean, val ext: DoubleArray, val int: DoubleArray,
    val cutDrill: Double, val formDrill: Double?,
) {
    val name get() = if (coarse) "M${plain(d)}" else "M${plain(d)}×${plain(pitch)}"
}

private fun plain(v: Double) = fmt(v, 3).trimEnd('0').trimEnd(',')

fun metricThreads(coarse: Boolean) = ThreadData.metric.filter { it.coarse == coarse }

// Basic profile per ISO 68-1, for a free diameter/pitch pair.
data class BasicThread(val h: Double, val d2: Double, val d1: Double, val d3: Double)
fun basicThread(d: Double, pitch: Double) =
    BasicThread(0.866025 * pitch, d - 0.649519 * pitch, d - 1.082532 * pitch, d - 1.226869 * pitch)
