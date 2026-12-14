package org.phioster.jarvis.brain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Uebersetzt SSE-Zeilen im OpenAI-Chat-Format in Textstuecke und, wenn das
 * Modell eines waehlt, einen Werkzeugaufruf.
 * Bewusst von HTTP getrennt, damit die Logik ohne Netz testbar ist.
 */
object SseParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun contentChunks(lines: Flow<String>): Flow<String> =
        stuecke(lines).filterIsInstance<BrainStueck.Text>().map { it.text }

    /**
     * Text wird sofort weitergereicht. Stuecke eines Werkzeugaufrufs
     * (`delta.tool_calls`) werden gesammelt; am Stromende kommt hoechstens
     * EIN [BrainStueck.Aufruf]. Ob der Dienst den Aufruf in einem Stueck oder
     * zerteilt schickt, mit oder ohne `index`, ist gleich.
     */
    fun stuecke(lines: Flow<String>): Flow<BrainStueck> = flow {
        var fertig = false
        val sammler = AufrufSammler()
        lines.collect { raw ->
            if (fertig) return@collect
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith(":")) return@collect
            if (!line.startsWith("data:")) return@collect

            val payload = line.removePrefix("data:").trim()
            if (payload == "[DONE]") {
                fertig = true
                return@collect
            }

            val delta = runCatching {
                json.parseToJsonElement(payload)
                    .jsonObject["choices"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("delta") as? JsonObject
            }.getOrNull() ?: return@collect

            val text = runCatching { (delta["content"] as? JsonPrimitive)?.contentOrNull }.getOrNull()
            if (!text.isNullOrEmpty()) emit(BrainStueck.Text(text))

            (delta["tool_calls"] as? JsonArray)?.forEach { eintrag ->
                val aufruf = eintrag as? JsonObject ?: return@forEach
                val index = (aufruf["index"] as? JsonPrimitive)?.intOrNull
                val funktion = aufruf["function"] as? JsonObject ?: return@forEach
                (funktion["name"] as? JsonPrimitive)?.contentOrNull?.let { sammler.name(index, it) }
                (funktion["arguments"] as? JsonPrimitive)?.contentOrNull?.let { sammler.argumente(index, it) }
            }
        }
        sammler.ersterAufruf()?.let { emit(BrainStueck.Aufruf(it)) }
    }
}
