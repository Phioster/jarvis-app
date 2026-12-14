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
        assertEquals("66800", fuerDieStimme("66\u202f800"))
        assertEquals("78000", fuerDieStimme("78\u202f000"))
        assertEquals("1234567", fuerDieStimme("1\u202f234\u202f567"))
    }

    @Test
    fun das_schmale_leerzeichen_wird_sonst_ein_normales() {
        assertEquals("etwa 66800 Euro", fuerDieStimme("etwa\u202f66\u202f800\u202fEuro"))
        assertEquals("Stand: 22. August 2026", fuerDieStimme("Stand:\u202f22.\u202fAugust\u202f2026"))
    }

    @Test
    fun auch_das_geschuetzte_und_das_schmale_leerzeichen_der_anderen_sorte() {
        assertEquals("5000 Euro", fuerDieStimme("5\u00a0000\u00a0Euro"))
        assertEquals("5000 Euro", fuerDieStimme("5\u2009000\u2009Euro"))
    }
}
