package org.phioster.jarvis.tts

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Text wird nur fuer die Synthese angepasst, nie fuer die Anzeige. Englische
 * Begriffe bleiben stehen (die Stimme hat dafuer ein eigenes Woerterbuch);
 * uebrig sind Striche, Zifferntrenner und Sonderleerzeichen.
 */
class SpeechTextTest {

    @Test
    fun englische_begriffe_bleiben_unveraendert() {
        // Die Stimme bringt ihr eigenes Woerterbuch fuer englische Begriffe mit.
        val satz = "Das Update für den Download ist in der Cloud, die Website vom Start-up auch."
        assertEquals(satz, fuerDieStimme(satz))
    }

    @Test
    fun namen_bleiben_wie_geschrieben() {
        // Aussprache einzelner Woerter regelt das Woerterbuch der Stimme
        // (espeak-ng-data.zip im Stimmen-Ordner), nicht die App.
        assertEquals("Gern, Stefan. Anna auch.", fuerDieStimme("Gern, Stefan. Anna auch."))
    }

    /**
     * Das Modell schreibt zusammengesetzte Woerter mit einem GESCHUETZTEN
     * Bindestrich (U+2011, am Geraet gemessen: `Start-up`, `Bitcoin-Preis`).
     * Ohne Vereinheitlichung liefe die Tabelle daran vorbei.
     */
    @Test
    fun der_geschuetzte_bindestrich_wird_vereinheitlicht() {
        assertEquals("Start-up", fuerDieStimme("Start‑up"))
        assertEquals("Start-up", fuerDieStimme("Start-up"))
    }

    @Test
    fun normaler_text_bleibt_wie_er_ist() {
        assertEquals("Guten Abend, Sir.", fuerDieStimme("Guten Abend, Sir."))
    }

    /**
     * Am Geraet gehoert (22.08.2026): „Ein Bitcoin kostet etwa 66 800 Euro" wurde
     * als „sechsundsechzig" + „achthundert" gesprochen, „78 000" als „achtundsiebzig
     * null null null", und aus „22. August" wurde „zweiundzwanzig August" statt
     * „zweiundzwanzigsten". Ursache: das Modell trennt mit U+202F (schmales
     * geschuetztes Leerzeichen), das espeak-ng nicht als Leerzeichen kennt.
     */
    @Test
    fun der_tausendertrenner_zwischen_ziffern_verschwindet() {
        assertEquals("sechsundsechzigtausendachthundert", fuerDieStimme("66\u202f800"))
        assertEquals("achtundsiebzigtausend", fuerDieStimme("78\u202f000"))
        assertEquals("1234567", fuerDieStimme("1\u202f234\u202f567"))
    }

    @Test
    fun das_schmale_leerzeichen_wird_sonst_ein_normales() {
        assertEquals("etwa sechsundsechzigtausendachthundert Euro", fuerDieStimme("etwa\u202f66\u202f800\u202fEuro"))
        assertEquals("Stand: 22. August zweitausendsechsundzwanzig", fuerDieStimme("Stand:\u202f22.\u202fAugust\u202f2026"))
    }

    @Test
    fun auch_das_geschuetzte_und_das_schmale_leerzeichen_der_anderen_sorte() {
        assertEquals("fünftausend Euro", fuerDieStimme("5\u00a0000\u00a0Euro"))
        assertEquals("fünftausend Euro", fuerDieStimme("5\u2009000\u2009Euro"))
    }

    // --- Zahlen ausschreiben: die Stimme hat ausgeschriebene Zahlen gelernt,
    // bei Ziffern stockt sie („ein ... undvierzig", am Geraet gehoert 14.12.2026).

    @Test
    fun zahlwoerter() {
        val erwartet = mapOf(
            0 to "null", 1 to "eins", 7 to "sieben", 10 to "zehn", 11 to "elf", 12 to "zwölf", 16 to "sechzehn",
            17 to "siebzehn", 20 to "zwanzig", 21 to "einundzwanzig", 30 to "dreißig", 41 to "einundvierzig",
            66 to "sechsundsechzig", 70 to "siebzig", 100 to "einhundert", 101 to "einhunderteins",
            120 to "einhundertzwanzig", 955 to "neunhundertfünfundfünfzig", 1000 to "eintausend",
            1001 to "eintausendeins", 2026 to "zweitausendsechsundzwanzig", 21000 to "einundzwanzigtausend",
            66800 to "sechsundsechzigtausendachthundert", 999999 to "neunhundertneunundneunzigtausendneunhundertneunundneunzig",
        )
        erwartet.forEach { (zahl, wort) -> assertEquals(wort, zahlwort(zahl), "$zahl") }
    }

    @Test
    fun ganze_zahlen_werden_ausgeschrieben() {
        assertEquals("Mindestspiel sieben, Höchstspiel einundvierzig Mikrometer.", fuerDieStimme("Mindestspiel 7, Höchstspiel 41 Mikrometer."))
        assertEquals("neunhundertfünfundfünfzig Umdrehungen pro Minute.", fuerDieStimme("955 Umdrehungen pro Minute."))
        assertEquals("Kernloch am Ende zwölf.", fuerDieStimme("Kernloch am Ende 12."))
    }

    @Test
    fun kommazahlen_bekommen_komma_und_einzelne_ziffern() {
        assertEquals("Mitte fünfundzwanzig Komma 3 6 5, plus/minus null Komma 0 1 5 Millimeter.", fuerDieStimme("Mitte 25,365, plus/minus 0,015 Millimeter."))
        assertEquals("Steigung eins Komma 2 5 Millimeter.", fuerDieStimme("Steigung 1,25 Millimeter."))
        assertEquals("Größtmaß fünfundzwanzig Komma 3 8.", fuerDieStimme("Größtmaß 25,38."))
    }

    @Test
    fun was_keine_schlichte_zahl_ist_bleibt_stehen() {
        listOf(
            "am 22. August",        // Ordnungszahl: liest die Stimme selbst
            "am 22.08. um 6:30 Uhr", // Datum und Uhrzeit
            "Bohrung 25 H7",         // bleibt: 25 wird ausgeschrieben, H7 nicht -- siehe unten
            "M8 und H7",
            "Version 1.2.3",
            "Nummer 007",
            "1 Millimeter",          // „eins Millimeter" waere falsch
            "1234567 Stueck",        // zu gross
        ).filter { it != "Bohrung 25 H7" }.forEach { assertEquals(it, fuerDieStimme(it), it) }
        assertEquals("Bohrung fünfundzwanzig H7", fuerDieStimme("Bohrung 25 H7"))
        assertEquals("sechsundsechzigtausendachthundert Euro", fuerDieStimme("66\u202f800 Euro"))
    }

    @Test
    fun abkuerzungen_werden_ausgesprochen() {
        // Am Geraet gehoert (15.12.2026): „bzw." wurde buchstaeblich vorgelesen.
        assertEquals("Welle beziehungsweise Bohrung.", fuerDieStimme("Welle bzw. Bohrung."))
        assertEquals("Stahl, zum Beispiel C45, und so weiter.", fuerDieStimme("Stahl, z. B. C45, usw."))
        assertEquals("zum Beispiel so, das heißt zirka zehn Stück.", fuerDieStimme("z.B. so, d. h. ca. 10 Stück."))
        assertEquals("gegebenenfalls eventuell inklusive.", fuerDieStimme("ggf. evtl. inkl."))
        assertEquals("unter anderem beziehungsweise.", fuerDieStimme("u. a. Bzw."))
    }

    @Test
    fun woerter_die_nur_so_aussehen_bleiben_stehen() {
        assertEquals("Das Deca.", fuerDieStimme("Das Deca."))
        assertEquals("ca-Wert", fuerDieStimme("ca-Wert"))
    }
}
