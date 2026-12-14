package org.phioster.jarvis.brain

import kotlinx.coroutines.flow.Flow

enum class Role { SYSTEM, USER, ASSISTANT }

data class ChatMessage(val role: Role, val content: String)

interface Brain {
    /** Liefert die Antwort als Strom von Textstuecken (Token oder groesser). */
    fun reply(history: List<ChatMessage>): Flow<String>
}
