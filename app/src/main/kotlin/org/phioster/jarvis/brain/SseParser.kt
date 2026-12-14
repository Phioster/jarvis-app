package org.phioster.jarvis.brain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Uebersetzt SSE-Zeilen im OpenAI-Chat-Format in reine Textstuecke.
 * Bewusst von HTTP getrennt, damit die Logik ohne Netz testbar ist.
 */
object SseParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun contentChunks(lines: Flow<String>): Flow<String> = flow {
        var fertig = false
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

            val text = runCatching {
                json.parseToJsonElement(payload)
                    .jsonObject["choices"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("delta")
                    ?.jsonObject?.get("content")
                    ?.jsonPrimitive?.content
            }.getOrNull()

            if (!text.isNullOrEmpty()) emit(text)
        }
    }
}
