package org.phioster.jarvis.brain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.phioster.jarvis.tools.ToolCall
import org.phioster.jarvis.tools.ToolSpec

enum class Role { SYSTEM, USER, ASSISTANT }

data class ChatMessage(val role: Role, val content: String)

/** Was ein Modell liefern kann: Text zum Sprechen oder die Wahl eines Werkzeugs. */
sealed interface BrainStueck {
    data class Text(val text: String) : BrainStueck
    data class Aufruf(val call: ToolCall) : BrainStueck
}

interface Brain {
    /** Liefert die Antwort als Strom von Textstuecken (Token oder groesser). */
    fun reply(history: List<ChatMessage>): Flow<String>

    /**
     * Wie [reply], aber das Modell darf eines der [werkzeuge] waehlen. Am Ende
     * des Stroms steht hoechstens EIN [BrainStueck.Aufruf].
     *
     * Vorgabe: ohne Werkzeuge, jedes Textstueck als [BrainStueck.Text].
     */
    fun antworte(history: List<ChatMessage>, werkzeuge: List<ToolSpec>): Flow<BrainStueck> =
        reply(history).map { BrainStueck.Text(it) }
}
