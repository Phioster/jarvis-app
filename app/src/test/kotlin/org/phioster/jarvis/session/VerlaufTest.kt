package org.phioster.jarvis.session

import org.phioster.jarvis.brain.ChatMessage
import org.phioster.jarvis.brain.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VerlaufTest {
    private var jetzt = 0L
    private fun verlauf(runden: Int = 10) = Verlauf(uhr = { jetzt }, runden = runden)

    @Test
    fun frage_und_antwort_stehen_in_reihenfolge() {
        val v = verlauf()
        v.frage("Was ist 12,5 mal 3,2")
        v.antwort("12,5 mal 3,2 gleich 40.")
        assertEquals(
            listOf(ChatMessage(Role.USER, "Was ist 12,5 mal 3,2"), ChatMessage(Role.ASSISTANT, "12,5 mal 3,2 gleich 40.")),
            v.nachrichten(),
        )
    }

    @Test
    fun nach_fuenf_minuten_ist_der_verlauf_leer() {
        val v = verlauf()
        v.frage("a"); v.antwort("b")
        jetzt = 300_000
        assertEquals(2, v.nachrichten().size)
        jetzt = 300_001
        assertTrue(v.nachrichten().isEmpty())
    }

    @Test
    fun eine_neue_frage_nach_ablauf_beginnt_von_vorn() {
        val v = verlauf()
        v.frage("alt"); v.antwort("alt")
        jetzt = 400_000
        v.frage("neu")
        assertEquals(listOf(ChatMessage(Role.USER, "neu")), v.nachrichten())
    }

    @Test
    fun jede_nachricht_verlaengert_die_frist() {
        val v = verlauf()
        v.frage("a"); v.antwort("b")
        jetzt = 200_000
        v.frage("c"); v.antwort("d")
        jetzt = 450_000
        assertEquals(4, v.nachrichten().size)
    }

    @Test
    fun es_bleiben_hoechstens_so_viele_runden() {
        val v = verlauf(runden = 2)
        repeat(3) { v.frage("f$it"); v.antwort("a$it") }
        assertEquals(listOf("f1", "a1", "f2", "a2"), v.nachrichten().map { it.content })
    }

    @Test
    fun eine_unbeantwortete_frage_laesst_sich_verwerfen() {
        val v = verlauf()
        v.frage("a"); v.antwort("b"); v.frage("ohne antwort")
        v.frageVerwerfen()
        assertEquals(listOf("a", "b"), v.nachrichten().map { it.content })
        // Eine Antwort wird nie verworfen.
        v.frageVerwerfen()
        assertEquals(listOf("a", "b"), v.nachrichten().map { it.content })
    }

    @Test
    fun leeren_entfernt_alles() {
        val v = verlauf()
        v.frage("a"); v.antwort("b")
        v.leeren()
        assertTrue(v.nachrichten().isEmpty())
    }
}
