package org.phioster.jarvis.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Die Stimme kommt aus einem Ordner auf dem Handy; hier wird nur geprueft, was darin liegt. */
class StimmOrdnerTest {

    private fun d(name: String, groesse: Long = 10, geaendert: Long = 1) = StimmDatei(name, groesse, geaendert)
    private val stimme = listOf(d("a.onnx"), d("a.onnx.json", 2))

    @Test
    fun eine_onnx_mit_json_und_sprachdaten_ist_ok() {
        val e = pruefeStimmOrdner(stimme + d("espeak-ng-data.zip", 3))
        assertIs<OrdnerErgebnis.Ok>(e)
        assertEquals("a.onnx", e.modell.name)
        assertEquals("a.onnx.json", e.config.name)
        assertNotNull(e.sprachdaten)
    }

    @Test
    fun sprachdaten_sind_freiwillig() {
        val e = pruefeStimmOrdner(stimme)
        assertIs<OrdnerErgebnis.Ok>(e)
        assertNull(e.sprachdaten)
    }

    @Test
    fun leerer_ordner_ist_fehler() {
        val e = pruefeStimmOrdner(emptyList())
        assertIs<OrdnerErgebnis.Fehler>(e)
        assertTrue("keine Stimme" in e.text, e.text)
    }

    @Test
    fun zwei_onnx_sind_fehler() {
        val e = pruefeStimmOrdner(stimme + d("b.onnx") + d("b.onnx.json"))
        assertIs<OrdnerErgebnis.Fehler>(e)
        assertTrue("mehrere" in e.text, e.text)
    }

    @Test
    fun fehlende_json_ist_fehler() {
        val e = pruefeStimmOrdner(listOf(d("a.onnx")))
        assertIs<OrdnerErgebnis.Fehler>(e)
        assertTrue("a.onnx.json" in e.text, e.text)
    }

    @Test
    fun leere_onnx_ist_fehler() {
        assertIs<OrdnerErgebnis.Fehler>(pruefeStimmOrdner(listOf(d("a.onnx", 0), d("a.onnx.json", 2))))
    }

    @Test
    fun leere_json_ist_fehler() {
        assertIs<OrdnerErgebnis.Fehler>(pruefeStimmOrdner(listOf(d("a.onnx"), d("a.onnx.json", 0))))
    }

    @Test
    fun fingerabdruck_aendert_sich_mit_groesse_und_zeit() {
        val a = (pruefeStimmOrdner(stimme) as OrdnerErgebnis.Ok).fingerabdruck
        val groesser = (pruefeStimmOrdner(listOf(d("a.onnx", 11), d("a.onnx.json", 2))) as OrdnerErgebnis.Ok).fingerabdruck
        val spaeter = (pruefeStimmOrdner(listOf(d("a.onnx", 10, 2), d("a.onnx.json", 2))) as OrdnerErgebnis.Ok).fingerabdruck
        val mitDaten = (pruefeStimmOrdner(stimme + d("espeak-ng-data.zip", 3)) as OrdnerErgebnis.Ok).fingerabdruck
        assertNotEquals(a, groesser)
        assertNotEquals(a, spaeter)
        assertNotEquals(a, mitDaten)
    }

    @Test
    fun fremde_dateien_aendern_den_fingerabdruck_nicht() {
        val a = (pruefeStimmOrdner(stimme) as OrdnerErgebnis.Ok).fingerabdruck
        val b = (pruefeStimmOrdner(stimme + d("notiz.txt")) as OrdnerErgebnis.Ok).fingerabdruck
        assertEquals(a, b)
    }

    @Test
    fun part_dateien_werden_ignoriert() {
        assertIs<OrdnerErgebnis.Ok>(pruefeStimmOrdner(stimme + d("b.onnx.part")))
    }

    @Test
    fun endung_zaehlt_ohne_gross_und_kleinschreibung() {
        val e = pruefeStimmOrdner(listOf(d("A.ONNX"), d("A.ONNX.json", 2)))
        assertIs<OrdnerErgebnis.Ok>(e)
    }
}
