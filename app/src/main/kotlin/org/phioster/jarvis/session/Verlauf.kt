package org.phioster.jarvis.session

import org.phioster.jarvis.brain.ChatMessage
import org.phioster.jarvis.brain.Role

/**
 * Der Gespraechsverlauf ueber mehrere Fragen hinweg -- gesprochen wie getippt.
 * So versteht das Modell eine Anschlussfrage wie „und mal 2".
 *
 * Nach [haltbarMs] ohne neue Nachricht gilt das Gespraech als beendet: die
 * naechste Frage beginnt von vorn. Sonst haengt an einer Frage am Nachmittag
 * noch der Zusammenhang vom Vormittag.
 */
class Verlauf(
    private val uhr: () -> Long,
    private val haltbarMs: Long = 300_000,
    private val runden: Int = 10,
) {
    private val liste = mutableListOf<ChatMessage>()
    private var zuletzt = 0L

    /** Leer, wenn die letzte Nachricht aelter als [haltbarMs] ist. */
    @Synchronized
    fun nachrichten(): List<ChatMessage> {
        verfallen()
        return liste.toList()
    }

    @Synchronized
    fun frage(text: String) = dazu(ChatMessage(Role.USER, text))

    @Synchronized
    fun antwort(text: String) = dazu(ChatMessage(Role.ASSISTANT, text))

    /**
     * Nimmt die letzte Frage zurueck, wenn sie ohne Antwort blieb (Dienstfehler).
     * Sonst ginge sie mit der naechsten Frage noch einmal ans Modell.
     */
    @Synchronized
    fun frageVerwerfen() {
        if (liste.lastOrNull()?.role == Role.USER) liste.removeAt(liste.lastIndex)
    }

    @Synchronized
    fun leeren() = liste.clear()

    private fun dazu(m: ChatMessage) {
        verfallen()
        liste += m
        zuletzt = uhr()
        while (liste.size > runden * 2) liste.removeAt(0)
    }

    private fun verfallen() {
        if (liste.isNotEmpty() && uhr() - zuletzt > haltbarMs) liste.clear()
    }
}
