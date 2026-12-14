package org.phioster.jarvis.brain

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Der Modellname darf nicht nur im Code stehen.
 *
 * Groq hat `llama-3.1-8b-instant` am 16.08.2026 abgeschaltet; die App fragte es
 * fest verdrahtet weiter an und bekam 404. Ohne einstellbares Modell gibt es
 * dagegen kein Mittel ausser einem neuen Build.
 */
class ModelOrDefaultTest {

    @Test
    fun ohne_eintrag_gilt_der_standard_des_anbieters() {
        assertEquals(Provider.GROQ.defaultModel, modelOrDefault("", Provider.GROQ))
        assertEquals(Provider.GEMINI.defaultModel, modelOrDefault(null, Provider.GEMINI))
    }

    @Test
    fun nur_leerzeichen_zaehlt_als_kein_eintrag() {
        assertEquals(Provider.GROQ.defaultModel, modelOrDefault("   ", Provider.GROQ))
    }

    @Test
    fun ein_eigener_eintrag_gewinnt_und_wird_beschnitten() {
        assertEquals("openai/gpt-oss-120b", modelOrDefault("  openai/gpt-oss-120b  ", Provider.GROQ))
    }
}
