package org.phioster.jarvis.brain

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SseParserTest {

    @Test
    fun liest_inhalt_aus_delta() = runTest {
        val raus = SseParser.contentChunks(
            flowOf(
                """data: {"choices":[{"delta":{"content":"Hal"}}]}""",
                """data: {"choices":[{"delta":{"content":"lo"}}]}""",
                "data: [DONE]",
            )
        ).toList()
        assertEquals(listOf("Hal", "lo"), raus)
    }

    @Test
    fun ignoriert_leerzeilen_und_kommentare() = runTest {
        val raus = SseParser.contentChunks(
            flowOf(
                "",
                ": ping",
                """data: {"choices":[{"delta":{"content":"A"}}]}""",
                "",
            )
        ).toList()
        assertEquals(listOf("A"), raus)
    }

    @Test
    fun ignoriert_delta_ohne_inhalt() = runTest {
        val raus = SseParser.contentChunks(
            flowOf(
                """data: {"choices":[{"delta":{"role":"assistant"}}]}""",
                """data: {"choices":[{"delta":{"content":"B"}}]}""",
            )
        ).toList()
        assertEquals(listOf("B"), raus)
    }

    @Test
    fun stoppt_bei_done() = runTest {
        val raus = SseParser.contentChunks(
            flowOf(
                """data: {"choices":[{"delta":{"content":"A"}}]}""",
                "data: [DONE]",
                """data: {"choices":[{"delta":{"content":"darf nicht kommen"}}]}""",
            )
        ).toList()
        assertEquals(listOf("A"), raus)
    }

    @Test
    fun ueberspringt_kaputtes_json_ohne_abzubrechen() = runTest {
        val raus = SseParser.contentChunks(
            flowOf(
                "data: {kaputt",
                """data: {"choices":[{"delta":{"content":"C"}}]}""",
            )
        ).toList()
        assertEquals(listOf("C"), raus)
    }

    @Test
    fun leerer_inhalt_wird_uebersprungen() = runTest {
        val raus = SseParser.contentChunks(
            flowOf(
                """data: {"choices":[{"delta":{"content":""}}]}""",
                """data: {"choices":[{"delta":{"content":"D"}}]}""",
            )
        ).toList()
        assertEquals(listOf("D"), raus)
    }
}
