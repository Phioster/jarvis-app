package org.phioster.jarvis.session

sealed interface SessionState {
    data object Idle : SessionState
    data class Listening(val partial: String = "") : SessionState
    data object Thinking : SessionState
    data class Speaking(val sentence: String) : SessionState

    /**
     * Der Dienst hat nicht geantwortet. Bleibt stehen, bis der naechste Versuch
     * beginnt -- ein gesprochener Fehler allein geht im Unterlauf der Wiedergabe
     * unter, und dann sieht die App aus, als sei nichts passiert.
     */
    data class Failed(val message: String) : SessionState
}
