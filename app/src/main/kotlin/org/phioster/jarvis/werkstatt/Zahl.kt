package org.phioster.jarvis.werkstatt

import java.util.Locale
import kotlin.math.abs

fun parseNumber(text: String): Double? {
    val t = text.trim().replace(',', '.')
    if (t.isEmpty() || t.count { it == '.' } > 1) return null
    return t.toDoubleOrNull()?.takeIf { it.isFinite() }
}

fun fmt(v: Double, decimals: Int): String {
    val s = String.format(Locale.ROOT, "%.${decimals}f", v)
    // -0,000 would read like a real negative deviation
    val clean = if (s.trimStart('-').all { it == '0' || it == '.' }) s.trimStart('-') else s
    return clean.replace('.', ',')
}

fun fmtDev(v: Double, decimals: Int): String {
    val body = fmt(abs(v), decimals)
    return when {
        body.all { it == '0' || it == ',' } -> body
        v > 0 -> "+$body"
        else -> "−$body"
    }
}
