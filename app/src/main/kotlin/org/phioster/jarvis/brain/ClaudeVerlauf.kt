package org.phioster.jarvis.brain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Der Verlauf in der Form, die Claudes Messages-API verlangt. */
data class ClaudeAnfrage(val system: String?, val nachrichten: List<ChatMessage>)

/** Wird gesprochen, wenn Claude die Antwort ablehnt oder weder Text noch Werkzeugwahl liefert. */
const val CLAUDE_ABLEHNUNG = "Dazu kann ich leider nichts sagen, Sir."

/**
 * Baut den App-Verlauf fuer Claude um:
 * - alle SYSTEM-Nachrichten werden zum getrennten Systemtext,
 * - leere Nachrichten entfallen,
 * - fuehrende ASSISTANT-Nachrichten entfallen (nach dem Kuerzen des Verlaufs
 *   kann eine vorn stehen; die API verlangt den Nutzer zuerst),
 * - gleiche Rollen hintereinander werden zu einer Nachricht.
 */
fun fuerClaude(history: List<ChatMessage>): ClaudeAnfrage {
    val system = history.filter { it.role == Role.SYSTEM }.map { it.content.trim() }
        .filter { it.isNotEmpty() }.joinToString("\n\n").ifEmpty { null }
    val nachrichten = mutableListOf<ChatMessage>()
    for (m in history) {
        if (m.role == Role.SYSTEM || m.content.isBlank()) continue
        if (nachrichten.isEmpty() && m.role == Role.ASSISTANT) continue
        val letzte = nachrichten.lastOrNull()
        if (letzte != null && letzte.role == m.role) {
            nachrichten[nachrichten.lastIndex] = letzte.copy(content = letzte.content + "\n" + m.content)
        } else {
            nachrichten += m
        }
    }
    return ClaudeAnfrage(system, nachrichten)
}

/**
 * Nur sichtbare ASCII-Zeichen. Alles andere (unsichtbare Zeichen aus der
 * Zwischenablage, Umlaute, Leerzeichen) lehnt die HTTP-Schicht mit einer
 * Ausnahme ab, deren Text den Schluessel enthaelt -- das darf nie gesprochen
 * oder protokolliert werden.
 */
fun schluesselBrauchbar(apiKey: String): Boolean = apiKey.isNotEmpty() && apiKey.all { it in '!'..'~' }

/**
 * Zerlegt das JSON-Schema eines Werkzeugs in das, was Claudes SDK getrennt
 * haben will: die Felder (als schlichte Maps/Listen/Zahlen/Texte) und die
 * Pflichtliste. Unlesbares wird zu "keine Felder" -- die Anfrage geht trotzdem.
 */
fun schemaFuerClaude(schema: String): Pair<Map<String, Any?>, List<String>> {
    val objekt = runCatching { Json.parseToJsonElement(schema) }.getOrNull() as? JsonObject
        ?: return emptyMap<String, Any?>() to emptyList()
    val felder = (objekt["properties"] as? JsonObject)?.mapValues { schlicht(it.value) }.orEmpty()
    val pflicht = (objekt["required"] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()
    return felder to pflicht
}

private fun schlicht(e: JsonElement): Any? = when (e) {
    is JsonNull -> null
    is JsonObject -> e.mapValues { schlicht(it.value) }
    is JsonArray -> e.map { schlicht(it) }
    is JsonPrimitive -> when {
        e.isString -> e.content
        e.booleanOrNull != null -> e.booleanOrNull
        e.longOrNull != null -> e.longOrNull
        else -> e.doubleOrNull ?: e.content
    }
}
