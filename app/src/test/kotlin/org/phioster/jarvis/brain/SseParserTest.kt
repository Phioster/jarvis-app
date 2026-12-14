package org.phioster.jarvis.brain

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.phioster.jarvis.tools.ToolCall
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

    private fun aufruf(index: String, name: String?, argumente: String): String {
        val n = name?.let { "\"name\":\"$it\"," }.orEmpty()
        val arg = argumente.replace("\\", "\\\\").replace("\"", "\\\"")
        return """data: {"choices":[{"delta":{"tool_calls":[{$index"function":{$n"arguments":"$arg"}}]}}]}"""
    }

    @Test
    fun stuecke_nur_text() = runTest {
        val raus = SseParser.stuecke(
            flowOf(
                """data: {"choices":[{"delta":{"content":"Hal"}}]}""",
                """data: {"choices":[{"delta":{"content":"lo"}}]}""",
                "data: [DONE]",
            )
        ).toList()
        assertEquals(listOf<BrainStueck>(BrainStueck.Text("Hal"), BrainStueck.Text("lo")), raus)
    }

    @Test
    fun stuecke_aufruf_in_drei_teilen() = runTest {
        val raus = SseParser.stuecke(
            flowOf(
                aufruf("\"index\":0,", "iso_toleranz", ""),
                aufruf("\"index\":0,", null, """{"nennmass":"25","""),
                aufruf("\"index\":0,", null, """"klasse":"H7"}"""),
                """data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
                "data: [DONE]",
            )
        ).toList()
        assertEquals(
            listOf<BrainStueck>(BrainStueck.Aufruf(ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "H7")))),
            raus,
        )
    }

    @Test
    fun stuecke_text_dann_aufruf() = runTest {
        val raus = SseParser.stuecke(
            flowOf(
                """data: {"choices":[{"delta":{"content":"Moment."}}]}""",
                aufruf("\"index\":0,", "gewinde", """{"bezeichnung":"M8"}"""),
                "data: [DONE]",
            )
        ).toList()
        assertEquals(
            listOf(BrainStueck.Text("Moment."), BrainStueck.Aufruf(ToolCall("gewinde", mapOf("bezeichnung" to "M8")))),
            raus,
        )
    }

    @Test
    fun stuecke_zwei_aufrufe_nur_der_erste() = runTest {
        val raus = SseParser.stuecke(
            flowOf(
                aufruf("\"index\":0,", "timer", """{"sekunden":300}"""),
                aufruf("\"index\":1,", "wetter", """{"tag":"heute"}"""),
                "data: [DONE]",
            )
        ).toList()
        assertEquals(listOf<BrainStueck>(BrainStueck.Aufruf(ToolCall("timer", mapOf("sekunden" to "300")))), raus)
    }

    @Test
    fun stuecke_aufruf_ohne_index_und_ohne_done() = runTest {
        val raus = SseParser.stuecke(flowOf(aufruf("", "gewinde", """{"bezeichnung":"M8"}"""))).toList()
        assertEquals(listOf<BrainStueck>(BrainStueck.Aufruf(ToolCall("gewinde", mapOf("bezeichnung" to "M8")))), raus)
    }

    @Test
    fun stuecke_kaputte_argumente_sind_kein_aufruf() = runTest {
        val raus = SseParser.stuecke(flowOf(aufruf("\"index\":0,", "timer", """{"sekunden":"""), "data: [DONE]")).toList()
        assertEquals(emptyList(), raus)
    }
}
