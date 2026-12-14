package org.phioster.jarvis.session

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import org.phioster.jarvis.brain.Brain
import org.phioster.jarvis.brain.BrainStueck
import org.phioster.jarvis.brain.ChatMessage
import org.phioster.jarvis.brain.Role
import org.phioster.jarvis.brain.SentenceSplitter
import org.phioster.jarvis.stt.Recognition
import org.phioster.jarvis.stt.SpeechInput
import org.phioster.jarvis.tools.ToolCall
import org.phioster.jarvis.tools.Tools
import org.phioster.jarvis.tools.anzeigeVon
import org.phioster.jarvis.tools.gesprochenVon
import org.phioster.jarvis.tts.Voice

/**
 * Wie lange eine Antwort gebraucht hat -- die Grundlage, um Anbieter zu
 * vergleichen. Beide Zeiten zaehlen ab dem Absenden der Frage an den Anbieter.
 * [bisTonMs] bleibt null, bis der erste Satz tatsaechlich zu hoeren ist.
 */
data class Messung(val anbieter: String, val bisTextMs: Long, val bisTonMs: Long?)

/** Die Messung als kurze Anzeige, z. B. „Claude · Text 0,6 s · Ton 1,4 s". */
fun Messung.alsZeile(): String {
    fun sek(ms: Long): String {
        val zehntel = (ms + 50) / 100
        return "${zehntel / 10},${zehntel % 10} s"
    }
    return listOfNotNull(
        anbieter.takeIf { it.isNotBlank() },
        "Text ${sek(bisTextMs)}",
        bisTonMs?.let { "Ton ${sek(it)}" },
    ).joinToString(" · ")
}

/**
 * Die Ablauflogik eines Gespraechs. Kennt bewusst keine Android-Klasse, damit
 * der gesamte Ablauf mit Fakes und virtueller Zeit testbar bleibt.
 *
 * Ablauf: zuhoeren -> denken -> sprechen -> wieder zuhoeren. Kommt im
 * Nachfrage-Fenster nichts, endet das Gespraech.
 */
class AssistantSession(
    private val speech: SpeechInput,
    private val brain: Brain,
    private val voice: Voice,
    private val systemPrompt: String,
    private val followUpWindowMs: Long = 6_000L,
    private val historyTurns: Int = 10,
    /** Name des Anbieters fuer die [Messung]; als Funktion, weil er sich in den Einstellungen aendern kann. */
    private val anbieter: () -> String = { "" },
    /** Zeitquelle in Millisekunden; im Test ein Zaehler. */
    private val uhr: () -> Long = System::currentTimeMillis,
    private val tools: Tools = Tools.Keine,
    /** Wird ueber Sitzungen hinweg geteilt, damit Anschlussfragen Zusammenhang haben. */
    private val verlauf: Verlauf = Verlauf(uhr, runden = historyTurns),
    /** Ob die Fragen dieser Sitzung getippt sind -- dann zaehlt bei Toleranzklassen die Schreibweise. */
    private val getippt: Boolean = false,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _messung = MutableStateFlow<Messung?>(null)

    /** Die Zeiten der letzten Antwort dieses Gespraechs, oder null, solange es keine gab. */
    val messung: StateFlow<Messung?> = _messung.asStateFlow()

    private val _ergebnis = MutableStateFlow<String?>(null)

    /** Der Satz des letzten Werkzeugs zur aktuellen Frage -- zum Stehenlassen und Ablesen. */
    val ergebnis: StateFlow<String?> = _ergebnis.asStateFlow()

    val history: List<ChatMessage> get() = verlauf.nachrichten()

    suspend fun converse() {
        var ersterDurchgang = true
        var nachgefragt = false
        var gescheitert = false
        try {
            while (true) {
                _state.value = SessionState.Listening()
                val gehoert = listenOnce(if (ersterDurchgang) null else followUpWindowMs)

                if (gehoert.isNullOrBlank()) {
                    // Beim ersten Anlauf einmal nachfragen, danach aufgeben.
                    // Im Nachfrage-Fenster ist Stille dagegen das normale Ende.
                    if (ersterDurchgang && !nachgefragt) {
                        nachgefragt = true
                        _state.value = SessionState.Speaking(REPROMPT)
                        voice.speak(REPROMPT)
                        continue
                    }
                    break
                }
                ersterDurchgang = false

                verlauf.frage(gehoert)
                _ergebnis.value = null
                _state.value = SessionState.Thinking

                val gesprochen = try {
                    // Groqs compound-mini beendet den Strom nach den Suchergebnissen
                    // gelegentlich ohne jeden Inhalt -- gemessen am 22.08.2026 in drei
                    // von fuenf Anfragen. Ein zweiter Versuch gehoert deshalb in die
                    // App: der Nutzer soll nicht dreimal dasselbe fragen muessen.
                    // Genau einer, nicht mehr -- sonst wird aus einer Stoerung eine
                    // Endlosschleife, die Kontingent verbrennt.
                    // Die Zeit zaehlt ab hier, ueber beide Versuche: ein leerer
                    // erster Versuch ist Wartezeit, die der Nutzer erlebt hat.
                    val start = uhr()
                    // Zuerst die Muster: ohne Netz, ohne Modell. Nur wenn keines
                    // greift, geht die Frage an den Anbieter.
                    val musterSatz = tools.handle(gehoert, getippt)
                    if (musterSatz != null) {
                        respond(start, fertigerSatz = musterSatz)
                    } else {
                        val ersterVersuch = respond(start)
                        val antwort = if (ersterVersuch.isBlank()) respond(start) else ersterVersuch
                        if (antwort.isBlank()) throw IllegalStateException(LEERE_ANTWORT)
                        antwort
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Der Fehler wird gesagt UND als Zustand gehalten. Nur zu sprechen
                    // reicht nicht: geht der Ton unter, bleibt eine stumme App zurueck,
                    // die aussieht, als habe sie nichts getan.
                    val satz = e.message?.takeIf { it.isNotBlank() } ?: STOERUNG
                    gescheitert = true
                    verlauf.frageVerwerfen()
                    _state.value = SessionState.Failed(satz)
                    voice.speak(satz)
                    voice.awaitDone()
                    break
                }
                verlauf.antwort(gesprochen)
            }
        } finally {
            // Ein Fehlschlag bleibt stehen, sonst waere er im selben Moment wieder
            // weg, in dem er entstanden ist. Der naechste Versuch setzt ihn zurueck,
            // weil die Schleife mit Listening beginnt.
            if (!gescheitert) _state.value = SessionState.Idle
        }
    }

    // Das Zeitfenster begrenzt nur die Wartezeit auf den SPRECHBEGINN, nicht
    // die Dauer der Aeusserung: sobald ein Partial oder Final eintrifft, ist
    // der Nutzer erkennbar am Sprechen, und der Zeitgeber wird verworfen. Ein
    // Zeitlimit ueber den GESAMTEN Vorgang (wie zuvor mit withTimeoutOrNull
    // um die ganze Sammelschleife) schneidet den Nutzer mitten im Satz ab,
    // sobald er laenger als followUpWindowMs braucht -- genau der gemeldete
    // Fehler.
    private suspend fun listenOnce(timeoutMs: Long?): String? = coroutineScope {
        var final: String? = null
        var sprechbeginn = false

        val sammelJob = launch {
            speech.listen().collect { r ->
                when (r) {
                    is Recognition.Partial -> {
                        sprechbeginn = true
                        _state.value = SessionState.Listening(r.text)
                    }
                    is Recognition.Final -> {
                        sprechbeginn = true
                        final = r.text
                    }
                    Recognition.Nothing -> final = null
                }
            }
        }

        // Greift nur, solange noch kein Element eingetroffen ist, das
        // Sprache anzeigt. Nach Ablauf ohne Sprechbeginn wird die
        // Sammelschleife abgebrochen (das laesst den Strom sauber enden,
        // sodass awaitClose in AndroidSpeechInput das Mikrofon freigibt).
        // Ist die Sammelschleife schon fertig, wird der Zeitgeber seinerseits
        // verworfen, statt bis zum Fensterende weiterzulaufen.
        val zeitgeber = timeoutMs?.let { ms ->
            launch {
                delay(ms)
                if (!sprechbeginn) sammelJob.cancel()
            }
        }

        sammelJob.join()
        zeitgeber?.cancel()
        final
    }

    /**
     * Spricht eine Antwort und liefert ihren Text. Mit [fertigerSatz] ist es der
     * Satz eines Werkzeugs, das schon ueber ein Muster gelaufen ist; sonst wird
     * das Modell gefragt, das mit Text antworten oder ein Werkzeug waehlen kann.
     */
    private suspend fun respond(start: Long, fertigerSatz: String? = null): String = coroutineScope {
        var laufende: Messung? = null
        val spiegel = launch {
            voice.speaking.filterNotNull().collect { satz ->
                _state.value = SessionState.Speaking(satz)
                // Erst nach dem ersten Text zaehlt ein Ton zu DIESER Antwort.
                laufende?.takeIf { it.bisTonMs == null }?.let {
                    laufende = it.copy(bisTonMs = uhr() - start)
                    _messung.value = laufende
                }
            }
        }

        val ganz = StringBuilder()
        fun ersterInhalt(wer: String) {
            if (laufende == null) {
                laufende = Messung(wer, uhr() - start, null)
                _messung.value = laufende
            }
        }
        // Der Satz eines Werkzeugs wird unveraendert gesprochen und bleibt stehen.
        suspend fun werkzeugSatz(roh: String) {
            // Anzeige und Verlauf bekommen den ganzen Satz, die Stimme den
            // gesprochenen Teil (bei einer Rechnung nur das Ergebnis).
            _ergebnis.value = anzeigeVon(roh)
            if (ganz.isNotBlank() && !ganz.last().isWhitespace()) ganz.append(' ')
            ganz.append(anzeigeVon(roh))
            val satz = gesprochenVon(roh)
            // Nur an Satzenden teilen: die Laengenregel des Teilers schnitte
            // sonst an einem Dezimalkomma („25," | „021").
            val teiler = SentenceSplitter(maxChars = Int.MAX_VALUE, ersteMaxChars = Int.MAX_VALUE)
            teiler.push(satz).forEach { voice.speak(it) }
            teiler.flush()?.let { voice.speak(it) }
        }

        if (fertigerSatz != null) {
            ersterInhalt(WERKZEUG)
            werkzeugSatz(fertigerSatz)
        } else {
            val splitter = SentenceSplitter()
            val anfrage = listOf(ChatMessage(Role.SYSTEM, systemPrompt)) + verlauf.nachrichten()
            var aufruf: ToolCall? = null

            brain.antworte(anfrage, tools.specs()).buffer().collect { stueck ->
                // Nach der Wahl eines Werkzeugs zaehlt kein weiterer Text und kein
                // zweiter Aufruf mehr: der Satz des Werkzeugs ist die Antwort.
                if (aufruf != null) return@collect
                when (stueck) {
                    is BrainStueck.Text -> {
                        if (stueck.text.isNotBlank()) ersterInhalt(anbieter())
                        ganz.append(stueck.text)
                        splitter.push(stueck.text).forEach { satz -> voice.speak(satz) }
                    }
                    is BrainStueck.Aufruf -> {
                        ersterInhalt(anbieter())
                        aufruf = stueck.call
                    }
                }
            }
            splitter.flush()?.let { satz -> voice.speak(satz) }
            aufruf?.let { call -> werkzeugSatz(tools.run(call)) }
        }
        // voice.speak() reiht jetzt nur noch ein und kehrt sofort zurueck
        // (maximaler Synthese-Vorlauf); erst hier, nachdem der letzte Satz
        // eingereiht ist, auf das tatsaechliche Ende der Wiedergabe warten --
        // sonst ginge die Zustandsmaschine zurueck ins Zuhoeren, waehrend
        // noch gesprochen wird.
        voice.awaitDone()
        spiegel.cancel()
        // Darf leer sein: ueber den zweiten Versuch entscheidet der Aufrufer.
        ganz.toString().trim()
    }

    private companion object {
        const val REPROMPT = "Wie bitte?"
        const val STOERUNG = "Etwas ist schiefgelaufen."
        const val LEERE_ANTWORT = "Der Dienst hat nichts geantwortet."

        /** Steht in der Zeitzeile, wenn ein Muster gegriffen hat und kein Anbieter gefragt wurde. */
        const val WERKZEUG = "Werkzeug"
    }
}
