package org.phioster.jarvis.stt

import kotlinx.coroutines.flow.Flow

sealed interface Recognition {
    data class Partial(val text: String) : Recognition
    data class Final(val text: String) : Recognition
    /** Nichts verstanden oder nur Stille. */
    data object Nothing : Recognition
}

interface SpeechInput {
    /**
     * Hoert eine Aeusserung ab. Der Strom endet, wenn die Aeusserung vorbei
     * ist — mit genau einem [Recognition.Final] oder [Recognition.Nothing]
     * als letztem Element.
     */
    fun listen(): Flow<Recognition>

    /** Beendet die laufende Aufnahme und liefert, was bis jetzt verstanden wurde. */
    fun stopListening() {}
}
