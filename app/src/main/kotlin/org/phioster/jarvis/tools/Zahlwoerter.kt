package org.phioster.jarvis.tools

/**
 * Deutsche Zahlen bis sechzig aus einem gesprochenen Satz, mit Einheit.
 *
 * Bewusst klein gehalten: Timer ueber einer Stunde sind selten, und jedes Wort
 * mehr in der Tabelle ist ein Wort mehr, das faelschlich greifen kann.
 */

private val EINER = mapOf(
    "ein" to 1, "eine" to 1, "einer" to 1, "eins" to 1,
    "zwei" to 2, "drei" to 3, "vier" to 4, "fünf" to 5, "fuenf" to 5,
    "sechs" to 6, "sieben" to 7, "acht" to 8, "neun" to 9,
)

private val ZEHNER = mapOf(
    "zehn" to 10, "elf" to 11, "zwölf" to 12, "zwoelf" to 12,
    "dreizehn" to 13, "vierzehn" to 14, "fünfzehn" to 15, "fuenfzehn" to 15,
    "sechzehn" to 16, "siebzehn" to 17, "achtzehn" to 18, "neunzehn" to 19,
    "zwanzig" to 20, "dreißig" to 30, "dreissig" to 30,
    "vierzig" to 40, "fünfzig" to 50, "fuenfzig" to 50, "sechzig" to 60,
)

private val EINHEIT = mapOf(
    "sekunde" to 1, "sekunden" to 1,
    "minute" to 60, "minuten" to 60,
    "stunde" to 3600, "stunden" to 3600,
)

private val MUSTER = Regex(
    """((?<![\d.,])\d{1,5}|[a-zäöüß]+)\s+(sekunden?|minuten?|stunden?)(?![a-zäöüß])""",
    RegexOption.IGNORE_CASE,
)

// Zwei Erklaerungen:
// - (?![a-zäöüß]) nach der Einheit: Sonst ist „Stunde" der Anfang von
//   „Stundenkilometer" und der Treffer faelscht die Eingabe.
// - \d{1,5} mit (?<!\d) davor, NICHT \d+: Der Ziffernschutz verhindert das
//   Hineinrutschen in laengere Ziffernfolgen, und die Begrenzung auf fuenf
//   Stellen haelt den Int-Ueberlauf fern (99999 * 3600 < Int.MAX).

// - (?<![\d.,]) schliesst auch Kommazahlen aus: bei „1,5 Stunden" traefe sonst
//   die 5 hinter dem Komma, und der Timer liefe fuenf Stunden.

/**
 * Die Dauerangabe im Satz, in Sekunden. null, wenn keine da ist -- oder mehr
 * als eine („1 Stunde 30 Minuten"): das rechnet das Modell zusammen, statt
 * dass hier stillschweigend nur die erste zaehlt.
 */
fun dauerInSekunden(text: String): Int? {
    val dauern = MUSTER.findAll(text.lowercase()).mapNotNull { treffer ->
        val zahl = zahl(treffer.groupValues[1]) ?: return@mapNotNull null
        val faktor = EINHEIT[treffer.groupValues[2]] ?: return@mapNotNull null
        zahl * faktor
    }.toList()
    return dauern.singleOrNull()
}

private fun zahl(wort: String): Int? {
    wort.toIntOrNull()?.let { return it }
    ZEHNER[wort]?.let { return it }
    EINER[wort]?.let { return it }
    // „fuenfundzwanzig" = Einer + und + Zehner. Die Reihenfolge ist im Deutschen
    // umgekehrt zur Schreibweise der Ziffern -- daher erst Gruppe 1, dann 2.
    val zusammen = Regex("""^([a-zäöüß]+)und([a-zäöüß]+)$""").find(wort) ?: return null
    val einer = EINER[zusammen.groupValues[1]] ?: return null
    val zehner = ZEHNER[zusammen.groupValues[2]] ?: return null
    return einer + zehner
}

/** Sekunden als sprechbare Dauer: 600 -> „10 Minuten". */
fun dauerInWorten(sekunden: Int): String = when {
    sekunden % 3600 == 0 && sekunden >= 3600 ->
        anzahl(sekunden / 3600, "eine Stunde", "Stunden")
    sekunden % 60 == 0 && sekunden >= 60 ->
        anzahl(sekunden / 60, "eine Minute", "Minuten")
    else -> anzahl(sekunden, "eine Sekunde", "Sekunden")
}

private fun anzahl(n: Int, einzahl: String, mehrzahl: String): String =
    if (n == 1) einzahl else "$n $mehrzahl"
