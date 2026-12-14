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
    return t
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
