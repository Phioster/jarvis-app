package org.phioster.jarvis.brain

/** Der Verlauf in der Form, die Claudes Messages-API verlangt. */
data class ClaudeAnfrage(val system: String?, val nachrichten: List<ChatMessage>)

/** Wird gesprochen, wenn Claude die Antwort ablehnt oder gar keinen Text liefert. */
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
