package org.phioster.jarvis.tts

import kotlinx.coroutines.flow.StateFlow

interface Voice {
    /**
     * Reiht den Satz zur Synthese und Wiedergabe ein und kehrt SOFORT
     * zurueck, sobald er eingereiht ist -- nicht erst, wenn er zu klingen
     * beginnt, und auch nicht erst, wenn er zu Ende gesprochen ist. So hat
     * die Synthese maximalen Vorlauf: sie kann so weit vorauslaufen, wie die
     * Warteschlange erlaubt, statt erst mit dem Klingen des vorigen Satzes zu
     * beginnen. Wann ein Satz tatsaechlich hoerbar wird, meldet [speaking].
     * Wer auf das Ende der gesamten Wiedergabe warten will, ruft [awaitDone].
     */
    suspend fun speak(sentence: String)

    /** Der Satz, der gerade tatsaechlich zu hoeren ist, oder null. */
    val speaking: StateFlow<String?>

    /** Bricht sofort ab und leert die Warteschlange. */
    fun stop()

    /**
     * Wartet, bis alles bisher per [speak] Eingereihte auch tatsaechlich zu
     * Ende gesprochen ist. Leere Standardimplementierung fuer Stimmen wie
     * [SystemVoice], die ohnehin blockierend sprechen.
     */
    suspend fun awaitDone() {}
}
