package org.phioster.jarvis.brain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Claudes Messages-API will den Systemtext getrennt, die erste Nachricht vom
 * Nutzer und die Rollen im Wechsel -- der Verlauf der App garantiert davon nichts.
 */
class ClaudeVerlaufTest {

    private fun u(t: String) = ChatMessage(Role.USER, t)
    private fun a(t: String) = ChatMessage(Role.ASSISTANT, t)
    private fun s(t: String) = ChatMessage(Role.SYSTEM, t)

    @Test
    fun der_systemtext_wird_herausgezogen() {
        val r = fuerClaude(listOf(s("Du bist Jarvis."), u("Hallo")))
        assertEquals("Du bist Jarvis.", r.system)
        assertEquals(listOf(u("Hallo")), r.nachrichten)
    }

    @Test
    fun ohne_systemtext_ist_system_null() {
        assertNull(fuerClaude(listOf(u("Hallo"))).system)
    }

    @Test
    fun mehrere_systemtexte_werden_verbunden() {
        assertEquals("A\n\nB", fuerClaude(listOf(s("A"), u("x"), s("B"))).system)
    }

    @Test
    fun ein_gekuerzter_verlauf_beginnt_trotzdem_mit_dem_nutzer() {
        val r = fuerClaude(listOf(s("S"), a("alt"), u("eins"), a("zwei"), u("drei")))
        assertEquals(listOf(u("eins"), a("zwei"), u("drei")), r.nachrichten)
    }

    @Test
    fun gleiche_rollen_hintereinander_werden_zusammengelegt() {
        val r = fuerClaude(listOf(u("eins"), u("zwei"), a("drei")))
        assertEquals(listOf(u("eins\nzwei"), a("drei")), r.nachrichten)
    }

    @Test
    fun leere_nachrichten_entfallen() {
        val r = fuerClaude(listOf(u("eins"), a("  "), u("zwei")))
        assertEquals(listOf(u("eins\nzwei")), r.nachrichten)
    }

    @Test
    fun claude_ist_anbieter_mit_haiku_als_standard() {
        assertEquals("Claude", Provider.ANTHROPIC.label)
        assertEquals("claude-haiku-5-5", Provider.ANTHROPIC.defaultModel)
        assertEquals("claude-haiku-5-5", modelOrDefault("", Provider.ANTHROPIC))
    }

    @Test
    fun groq_bleibt_der_erste_anbieter() {
        assertEquals(Provider.GROQ, Provider.entries.first())
    }

    /**
     * Ein Schluessel mit unsichtbarem oder Nicht-ASCII-Zeichen laesst OkHttp eine
     * Ausnahme werfen, deren Text den Schluessel enthaelt -- und die App spricht
     * Fehlertexte aus. Solche Schluessel gelten deshalb als "keiner hinterlegt".
     */
    @Test
    fun schluessel_mit_fremden_zeichen_gilt_als_ungueltig() {
        assertEquals(true, schluesselBrauchbar("sk-ant-abc_DEF-123"))
        assertEquals(false, schluesselBrauchbar(""))
        assertEquals(false, schluesselBrauchbar("sk-ant\u200babc"))
        assertEquals(false, schluesselBrauchbar("sk ant"))
        assertEquals(false, schluesselBrauchbar("schlüssel"))
    }

    @Test
    fun schema_wird_in_felder_und_pflichtliste_zerlegt() {
        val (felder, pflicht) = schemaFuerClaude(
            """{"type":"object","properties":{"sekunden":{"type":"integer","minimum":1,"description":"Dauer"},""" +
                """"tag":{"type":"string","enum":["heute","morgen"]}},"required":["sekunden"]}""",
        )
        assertEquals(listOf("sekunden"), pflicht)
        assertEquals(
            mapOf(
                "sekunden" to mapOf("type" to "integer", "minimum" to 1L, "description" to "Dauer"),
                "tag" to mapOf("type" to "string", "enum" to listOf("heute", "morgen")),
            ),
            felder,
        )
    }

    @Test
    fun unlesbares_schema_wird_leer() {
        assertEquals(emptyMap<String, Any?>() to emptyList<String>(), schemaFuerClaude("kein json"))
        assertEquals(emptyMap<String, Any?>() to emptyList<String>(), schemaFuerClaude("{}"))
    }
}
