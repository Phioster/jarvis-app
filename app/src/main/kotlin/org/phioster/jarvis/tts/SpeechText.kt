package org.phioster.jarvis.tts

/**
 * Bereitet einen Satz fuer die Synthese auf -- NUR fuer die Synthese.
 *
 * Die deutsche Piper-Stimme phonemisiert ueber espeak-ng mit deutschem
 * Regelsatz. Englische Woerter werden dabei deutsch gelesen: „Cloud" klingt wie
 * „kluud", „Start-up" wie „start-upp". Am Geraet gemeldet am 22.08.2026.
 *
 * Wer das anwendet, darf das Ergebnis NICHT anzeigen: auf dem Bildschirm soll
 * „Cloud" stehen, nicht „Klaud". Deshalb sitzt der Aufruf in [PiperVoice]
 * ausschliesslich am Uebergang zur Synthese, waehrend der angezeigte Text der
 * ursprungliche bleibt.
 */
fun fuerDieStimme(text: String): String {
    var t = text
    STRICHE.forEach { t = t.replace(it, '-') }
    // Erst der Tausendertrenner: er muss GANZ verschwinden, sonst zerfaellt die
    // Zahl in zwei. Am Geraet gehoert: aus „66 800 Euro" wurde „sechsundsechzig
    // achthundert", aus „78 000" sogar „achtundsiebzig null null null".
    t = ZIFFERNTRENNER.replace(t, "")
    // Was danach noch an Sonderleerzeichen uebrig ist, wird ein gewoehnliches --
    // espeak erkennt sie nicht als Wortgrenze, und dann geht auch die Ordnungszahl
    // verloren: „22. August" wurde zu „zweiundzwanzig August".
    LEERZEICHEN.forEach { t = t.replace(it, ' ') }
    return zahlenAusschreiben(abkuerzungenAusschreiben(t))
}

// Die Stimme liest „bzw." buchstaeblich vor. Nur mit Punkt und als eigenes
// Wort: „ca-Wert" und „Deca." bleiben, was sie sind.
private val ABKUERZUNGEN = listOf(
    "z\\.\\s?B\\." to "zum Beispiel",
    "d\\.\\s?h\\." to "das heißt",
    "u\\.\\s?a\\." to "unter anderem",
    "bzw\\." to "beziehungsweise",
    "usw\\." to "und so weiter",
    "bspw\\." to "beispielsweise",
    "ca\\." to "zirka",
    "ggf\\." to "gegebenenfalls",
    "evtl\\." to "eventuell",
    "inkl\\." to "inklusive",
    "exkl\\." to "exklusive",
    "zzgl\\." to "zuzüglich",
    "vgl\\." to "vergleiche",
    "sog\\." to "sogenannte",
    "mind\\." to "mindestens",
).map { (muster, wort) -> Regex("(?<![\\p{L}\\d])$muster(\\s*$)?", RegexOption.IGNORE_CASE) to wort }

private fun abkuerzungenAusschreiben(text: String): String {
    var t = text
    // Steht die Abkuerzung am Satzende, war ihr Punkt zugleich der Schlusspunkt.
    ABKUERZUNGEN.forEach { (muster, wort) ->
        t = muster.replace(t) { if (it.groups[1] != null) "$wort." else wort }
    }
    return t
}

/**
 * Schreibt schlichte Zahlen aus: „41" wird „einundvierzig", „25,365" wird
 * „fünfundzwanzig Komma 3 6 5". Die Stimme ist an einem Hoerbuch gelernt, in
 * dem Zahlen ausgeschrieben stehen; bei Ziffern setzt die Lautschrift eine
 * Wortgrenze mitten in die Zahl, und die Stimme stockt („ein ... undvierzig").
 *
 * Alles, was keine schlichte Zahl ist, bleibt stehen und wird wie bisher
 * gelesen: Ordnungszahlen und Daten („22. August", „22.08."), Uhrzeiten,
 * Zahlen an Buchstaben („M8", „H7"), fuehrende Nullen, mehr als sechs Stellen
 * -- und die einzelne 1, die vor einem Hauptwort „ein" heissen muesste.
 */
private fun zahlenAusschreiben(text: String): String = ZAHL.replace(text) { m ->
    val ganz = m.groupValues[1]
    val nachkomma = m.groupValues[2]
    val danach = text.substring(m.range.last + 1)
    val bleibt = ganz.length > 6 ||
        (ganz.length > 1 && ganz.startsWith('0')) ||
        (ganz == "1" && nachkomma.isEmpty()) ||
        NACH_ORDNUNGSZAHL.containsMatchIn(danach)
    if (bleibt) return@replace m.value
    val wort = zahlwort(ganz.toInt())
    if (nachkomma.isEmpty()) wort else "$wort Komma " + nachkomma.toList().joinToString(" ")
}

private val ZAHL = Regex("""(?<![\p{L}\d.:])(\d+)(?:,(\d+))?(?![\p{L}\d:])""")

// Ein Punkt mit Ziffer oder Wort dahinter: Datum, Version oder Ordnungszahl.
private val NACH_ORDNUNGSZAHL = Regex("""^\.(\d|\s*\p{L})""")

private val EINER = listOf(
    "null", "ein", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf",
    "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn",
)
private val ZEHNER = listOf("", "", "zwanzig", "dreißig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig")

/** Das Zahlwort fuer 0 bis 999999, zusammengeschrieben wie im Buch. */
fun zahlwort(n: Int): String {
    require(n in 0..999_999)
    // [amEnde]: nur die allein oder zuletzt stehende 1 heisst „eins".
    fun unterTausend(x: Int, amEnde: Boolean): String {
        val hunderter = x / 100
        val rest = x % 100
        val vorn = if (hunderter > 0) EINER[hunderter] + "hundert" else ""
        val hinten = when {
            rest == 0 -> ""
            rest == 1 -> if (amEnde) "eins" else "ein"
            rest < 20 -> EINER[rest]
            rest % 10 == 0 -> ZEHNER[rest / 10]
            else -> EINER[rest % 10] + "und" + ZEHNER[rest / 10]
        }
        return vorn + hinten
    }
    if (n == 0) return "null"
    val tausender = n / 1000
    val rest = n % 1000
    return (if (tausender > 0) unterTausend(tausender, amEnde = false) + "tausend" else "") + unterTausend(rest, amEnde = true)
}

/**
 * Striche, die das Modell schreibt und espeak nicht als Bindestrich erkennt --
 * gemessen: `Start‑up` und `Bitcoin‑Preis` kamen mit U+2011 (geschuetzter
 * Bindestrich) an. Ohne Vereinheitlichung liest espeak sie nicht als Bindestrich.
 */
private val LEERZEICHEN = charArrayOf('\u00a0', '\u2007', '\u2008', '\u2009', '\u202f')

/**
 * Ein Sonderleerzeichen ZWISCHEN zwei Ziffern ist ein Tausendertrenner und muss
 * spurlos weg. Bewusst nur diese Zeichen, nicht das gewoehnliche Leerzeichen:
 * das Modell benutzt U+202F, und „5 Euro 000" gaebe es sonst als Kollateralschaden.
 */
private val ZIFFERNTRENNER = Regex("(?<=\\d)[\u00a0\u2007\u2008\u2009\u202f](?=\\d)")

private val STRICHE = charArrayOf('‐', '‑', '‒', '–', '—', '−')
