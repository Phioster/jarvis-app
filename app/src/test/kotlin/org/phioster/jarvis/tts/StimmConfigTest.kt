package org.phioster.jarvis.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Was die App aus der Begleitdatei (`*.onnx.json`) einer Piper-Stimme liest. */
class StimmConfigTest {

    private val minimal = """{"audio":{"sample_rate":22050},"phoneme_id_map":{"_":[0],"a":[14]}}"""

    @Test
    fun skalen_werden_aus_der_begleitdatei_gelesen() {
        val s = leseSkalen("""{"inference":{"noise_scale":0.6,"length_scale":1.1,"noise_w":0.4}}""")
        assertEquals(Skalen(0.6f, 1.1f, 0.4f), s)
    }

    @Test
    fun ohne_abschnitt_gelten_die_ruhigen_werte() {
        assertEquals(Skalen(0.5f, 1.0f, 0.333f), leseSkalen(minimal))
    }

    @Test
    fun ein_fehlendes_feld_faellt_einzeln_zurueck() {
        assertEquals(Skalen(0.7f, 1.0f, 0.333f), leseSkalen("""{"inference":{"noise_scale":0.7}}"""))
    }

    @Test
    fun kaputte_begleitdatei_gibt_die_ruhigen_werte() {
        assertEquals(Skalen(0.5f, 1.0f, 0.333f), leseSkalen("kein json"))
    }

    @Test
    fun unsinnige_werte_fallen_zurueck() {
        assertEquals(
            Skalen(0.5f, 1.0f, 0.333f),
            leseSkalen("""{"inference":{"noise_scale":-1,"length_scale":0,"noise_w":"viel"}}"""),
        )
    }

    @Test
    fun piper_begleitdatei_wird_erkannt() {
        assertTrue(istPiperConfig(minimal))
    }

    @Test
    fun andere_dateien_sind_keine_piper_begleitdatei() {
        assertFalse(istPiperConfig("{}"))
        assertFalse(istPiperConfig("kein json"))
        assertFalse(istPiperConfig("""{"audio":{"sample_rate":22050},"phoneme_id_map":{}}"""))
        assertFalse(istPiperConfig("""{"phoneme_id_map":{"_":[0]}}"""))
    }

    // sherpa-onnx beendet den Prozess nativ, wenn einer dieser Schluessel fehlt:
    // sample_rate, n_speakers, language, comment.

    private val eigeneStimme = """{"audio":{"sample_rate":22050},"espeak":{"voice":"de"},"phoneme_type":"espeak",
        "num_speakers":1,"phoneme_id_map":{"_":[0]}}"""

    @Test
    fun metadaten_enthalten_immer_eine_sprache() {
        val m = onnxMetadatenAus(eigeneStimme).toMap()
        assertEquals("de", m["language"])
        assertEquals("22050", m["sample_rate"])
        assertEquals("1", m["n_speakers"])
        assertEquals("piper", m["comment"])
        assertEquals("vits", m["model_type"])
        assertEquals("de", m["voice"])
        assertEquals("1", m["has_espeak"])
    }

    @Test
    fun die_sprache_kommt_aus_der_begleitdatei_wenn_sie_dort_steht() {
        val mitSprache = eigeneStimme.replaceFirst("{", """{"language":{"code":"de_DE","name_english":"German"},""")
        assertEquals("German", onnxMetadatenAus(mitSprache).toMap()["language"])
    }

    /**
     * Am Geraet gemessen (14.12.2026): Piper 1.8.0 schreibt fuenf Doppellaute
     * (z. B. "aɪ" mit ID 161) in die Lauttabelle. sherpa-onnx liest nur
     * Einzelzeichen und beendet sonst den Prozess. Training und Synthese
     * zerlegen ohnehin zeichenweise -- die Eintraege werden nie benutzt.
     */
    @Test
    fun tokens_enthalten_nur_einzelzeichen() {
        val cfg = """{"phoneme_id_map":{"_":[0],"a":[14],"aɪ":[161],"ɪ":[74]," ":[3]}}"""
        assertEquals("_ 0\n  3\na 14\nɪ 74\n", tokensAus(cfg))
    }

    @Test
    fun zeichen_ausserhalb_der_grundebene_zaehlen_als_ein_zeichen() {
        // U+1D11E ist in UTF-16 zwei Einheiten, aber EIN Zeichen.
        val cfg = """{"phoneme_id_map":{"\ud834\udd1e":[5]}}"""
        assertEquals("\ud834\udd1e 5\n", tokensAus(cfg))
    }

    @Test
    fun sprechtempo_ist_etwas_langsamer_als_die_stimme_vorgibt() {
        // Nach Gehoer gewaehlt (15.12.2026, Hoerprobe Tempo, Variante 3).
        assertEquals(1.07f, sprechLaenge(Skalen(0.5f, 1.0f, 0.333f)), 0.0001f)
        assertEquals(1.284f, sprechLaenge(Skalen(0.5f, 1.2f, 0.333f)), 0.0001f)
    }

    @Test
    fun nach_jedem_satz_folgt_eine_viertelsekunde_stille() {
        val mit = mitSatzpause(shortArrayOf(5, -7, 9), abtastrate = 22050)
        assertEquals(3 + 5512, mit.size)
        assertEquals(listOf<Short>(5, -7, 9), mit.take(3))
        assertEquals(true, mit.drop(3).all { it == 0.toShort() })
    }
}
