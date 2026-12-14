package org.phioster.jarvis.werkstatt

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface Rechnung {
    data class Wert(val zahl: BigDecimal) : Rechnung
    data class Fehler(val satz: String) : Rechnung
}

private const val UNVERSTANDEN = "Den Ausdruck verstehe ich nicht."
private const val DURCH_NULL = "Durch null kann ich nicht teilen."
private const val ZU_GROSS = "Das Ergebnis ist zu groß für mich."

private class RechenFehler(val satz: String) : Exception(satz)

/**
 * Rechnet einen Ausdruck aus. Plus, Minus, Mal und Geteilt laufen dezimal
 * genau (0,1 + 0,2 ist 0,3) -- bei Massen im Mikrometerbereich darf kein
 * Binaerbruch-Rest auftauchen. Nur Wurzel, Winkelfunktionen und gebrochene
 * Potenzen gehen ueber Gleitkomma.
 *
 * Winkel in Grad. Komma oder Punkt als Dezimalzeichen, kein Tausendertrenner.
 */
fun rechne(ausdruck: String): Rechnung = try {
    val p = Parser(zerlege(ausdruck))
    val wert = p.summe()
    if (!p.amEnde()) throw RechenFehler(UNVERSTANDEN)
    Rechnung.Wert(wert)
} catch (e: RechenFehler) {
    Rechnung.Fehler(e.satz)
} catch (e: ArithmeticException) {
    Rechnung.Fehler(UNVERSTANDEN)
}

/** Hoechstens vier Nachkommastellen, kaufmaennisch gerundet, ohne Endnullen, mit Komma. */
fun zahlText(z: BigDecimal): String {
    val r = z.setScale(4, RoundingMode.HALF_UP)
    if (r.signum() == 0) return "0"
    return r.stripTrailingZeros().toPlainString().replace('.', ',')
}

private sealed interface Teil {
    data class Zahl(val wert: BigDecimal) : Teil
    data class Zeichen(val z: Char) : Teil
    data class Wort(val name: String) : Teil
}

private val WORT_ALS_ZEICHEN = mapOf(
    "mal" to '*', "x" to '*', "durch" to '/', "geteilt" to '/', "plus" to '+', "minus" to '-', "hoch" to '^',
)
private val ZEICHEN_ERSATZ = mapOf('×' to '*', '·' to '*', ':' to '/', '÷' to '/', '−' to '-', '–' to '-')
private val FUNKTIONEN = setOf("wurzel", "sqrt", "sin", "cos", "tan")

private fun zerlege(text: String): List<Teil> {
    val aus = mutableListOf<Teil>()
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c.isWhitespace() -> i++
            c.isDigit() -> {
                var j = i
                while (j < text.length && text[j].isDigit()) j++
                if (j + 1 < text.length && (text[j] == ',' || text[j] == '.') && text[j + 1].isDigit()) {
                    j++
                    while (j < text.length && text[j].isDigit()) j++
                }
                aus += Teil.Zahl(BigDecimal(text.substring(i, j).replace(',', '.')))
                i = j
            }
            c == 'π' -> { aus += Teil.Wort("pi"); i++ }
            c.isLetter() -> {
                var j = i
                while (j < text.length && text[j].isLetter()) j++
                val wort = text.substring(i, j).lowercase()
                val z = WORT_ALS_ZEICHEN[wort]
                aus += when {
                    z != null -> Teil.Zeichen(z)
                    wort == "pi" || wort in FUNKTIONEN -> Teil.Wort(wort)
                    else -> throw RechenFehler(UNVERSTANDEN)
                }
                i = j
            }
            else -> {
                val z = ZEICHEN_ERSATZ[c] ?: c
                if (z !in "+-*/^()") throw RechenFehler(UNVERSTANDEN)
                aus += Teil.Zeichen(z)
                i++
            }
        }
    }
    return aus
}

private class Parser(private val teile: List<Teil>) {
    private var pos = 0

    fun amEnde() = pos >= teile.size
    private fun zeichen(z: Char): Boolean {
        val t = teile.getOrNull(pos)
        if (t is Teil.Zeichen && t.z == z) { pos++; return true }
        return false
    }

    fun summe(): BigDecimal {
        var w = produkt()
        while (true) {
            w = when {
                zeichen('+') -> w.add(produkt())
                zeichen('-') -> w.subtract(produkt())
                else -> return w
            }
        }
    }

    private fun produkt(): BigDecimal {
        var w = vorzeichen()
        while (true) {
            w = when {
                zeichen('*') -> grenze(w.multiply(vorzeichen()))
                zeichen('/') -> {
                    val d = vorzeichen()
                    if (d.signum() == 0) throw RechenFehler(DURCH_NULL)
                    w.divide(d, MathContext.DECIMAL64)
                }
                else -> return w
            }
        }
    }

    // Das Vorzeichen bindet schwaecher als die Potenz: -2^2 ist -4.
    private fun vorzeichen(): BigDecimal = when {
        zeichen('-') -> vorzeichen().negate()
        zeichen('+') -> vorzeichen()
        else -> potenz()
    }

    // Rechtsassoziativ: 2^3^2 ist 2^9.
    private fun potenz(): BigDecimal {
        val basis = atom()
        if (!zeichen('^')) return basis
        val hoch = vorzeichen()
        val ganz = runCatching { hoch.intValueExact() }.getOrNull()
        if (ganz != null && abs(ganz) <= 999) {
            if (ganz >= 0) return grenze(basis.pow(ganz))
            if (basis.signum() == 0) throw RechenFehler(DURCH_NULL)
            return BigDecimal.ONE.divide(grenze(basis.pow(-ganz)), MathContext.DECIMAL64)
        }
        return ausDouble(basis.toDouble().pow(hoch.toDouble()))
    }

    private fun atom(): BigDecimal {
        val t = teile.getOrNull(pos) ?: throw RechenFehler(UNVERSTANDEN)
        pos++
        return when (t) {
            is Teil.Zahl -> t.wert
            is Teil.Zeichen -> {
                if (t.z != '(') throw RechenFehler(UNVERSTANDEN)
                val w = summe()
                if (!zeichen(')')) throw RechenFehler(UNVERSTANDEN)
                w
            }
            is Teil.Wort -> {
                if (t.name == "pi") return BigDecimal(Math.PI.toString())
                if (!zeichen('(')) throw RechenFehler(UNVERSTANDEN)
                val x = summe().toDouble()
                if (!zeichen(')')) throw RechenFehler(UNVERSTANDEN)
                val rad = Math.toRadians(x)
                ausDouble(
                    when (t.name) {
                        "wurzel", "sqrt" -> sqrt(x)
                        "sin" -> sin(rad)
                        "cos" -> cos(rad)
                        // Bei 90 Grad liefert Gleitkomma eine riesige Zahl statt "gibt es nicht".
                        else -> if (abs(cos(rad)) < 1e-12) Double.NaN else sin(rad) / cos(rad)
                    },
                )
            }
        }
    }

    private fun ausDouble(d: Double): BigDecimal {
        if (d.isNaN()) throw RechenFehler("Das lässt sich nicht berechnen.")
        if (d.isInfinite()) throw RechenFehler(ZU_GROSS)
        return grenze(BigDecimal(d.toString()))
    }

    private fun grenze(w: BigDecimal): BigDecimal {
        if (w.precision() - w.scale() > 30) throw RechenFehler(ZU_GROSS)
        return w
    }
}
