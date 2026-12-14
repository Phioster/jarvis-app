package org.phioster.jarvis.fakes

import org.phioster.jarvis.tools.ToolCall
import org.phioster.jarvis.tools.ToolSpec
import org.phioster.jarvis.tools.Tools
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.yield
import org.phioster.jarvis.brain.Brain
import org.phioster.jarvis.brain.BrainStueck
import org.phioster.jarvis.brain.ChatMessage
import org.phioster.jarvis.stt.Recognition
import org.phioster.jarvis.stt.SpeechInput
import org.phioster.jarvis.tts.Voice

/**
 * Gibt bei jedem [listen] das naechste vorbereitete Ergebnis zurueck.
 * Ist die Liste erschoepft, wird [Recognition.Nothing] geliefert.
 *
 * [delayBetweenMs], falls gesetzt, wird vor jedem Element eingelegt (echte
 * Suspendierung ueber virtuelle Zeit) -- damit sich lange Aeusserungen
 * simulieren lassen, die deutlich laenger dauern als ein Zeitfenster wie
 * followUpWindowMs, oder auch schlichtes Schweigen, das laenger anhaelt als
 * das Fenster wartet.
 */
class FakeSpeechInput(
    private val utterances: MutableList<List<Recognition>>,
    private val delayBetweenMs: Long = 0L,
) : SpeechInput {
    var listenCount = 0
        private set

    override fun listen(): Flow<Recognition> = flow {
        listenCount++
        val next = if (utterances.isEmpty()) listOf(Recognition.Nothing) else utterances.removeAt(0)
        next.forEach { r ->
            if (delayBetweenMs > 0) delay(delayBetweenMs)
            emit(r)
            // Ein echter Recognizer liefert seine Teilergebnisse ueber asynchrone
            // Callbacks und hat damit echte Suspendierungspunkte. Dieser Fake ist
            // synchron; ohne yield() kaeme ein nebenlaeufiger Collector unter dem
            // Testdispatcher nie zum Zug und wuerde Zwischenzustaende verpassen.
            yield()
        }
    }
}

/** Gibt die vorbereiteten Stuecke aus, unabhaengig vom Verlauf. */
class FakeBrain(private val chunks: List<String>) : Brain {
    var lastHistory: List<ChatMessage> = emptyList()
        private set

    override fun reply(history: List<ChatMessage>): Flow<String> = flow {
        lastHistory = history
        chunks.forEach { emit(it) }
    }
}

/** Merkt sich, was gesprochen wurde, und meldet ueber [speaking], was gerade "hoerbar" ist. */
class FakeVoice : Voice {
    val spoken = mutableListOf<String>()
    var stopCount = 0
        private set

    private val _speaking = MutableStateFlow<String?>(null)
    override val speaking: StateFlow<String?> = _speaking.asStateFlow()

    override suspend fun speak(sentence: String) {
        spoken += sentence
        _speaking.value = sentence
        // yield() wie in FakeSpeechInput: ohne echten Suspendierungspunkt
        // kaeme ein nebenlaeufiger Collector (siehe AssistantSession.respond)
        // nie zum Zug und wuerde diesen Wert verpassen, bevor er gleich
        // wieder auf null gesetzt wird.
        yield()
        _speaking.value = null
    }

    override fun stop() {
        stopCount++
        _speaking.value = null
    }
}

/**
 * Scheitert so, wie ein Dienstfehler scheitert: der Strom wirft, sobald er
 * gesammelt wird. Genau das tat Groq am 22.08.2026 mit HTTP 404, nachdem das
 * eingebaute Modell abgeschaltet worden war.
 */
class FailingBrain(private val error: Throwable) : Brain {
    override fun reply(history: List<ChatMessage>): Flow<String> = flow { throw error }
}

/**
 * Liefert bei jedem Aufruf die naechste vorbereitete Antwort. Bildet den Fall
 * nach, den compound-mini am 22.08.2026 in drei von fuenf Anfragen zeigte: der
 * Strom endet nach den Suchergebnissen, ohne je Inhalt zu senden.
 */
class FlakyBrain(private val antworten: MutableList<List<String>>) : Brain {
    var aufrufe = 0
        private set

    override fun reply(history: List<ChatMessage>): Flow<String> = flow {
        aufrufe++
        val naechste = if (antworten.isEmpty()) emptyList() else antworten.removeAt(0)
        naechste.forEach { emit(it) }
    }
}


/**
 * Liefert fuer die vorbereiteten Saetze eine Werkzeugantwort, fuer alles andere
 * null. Zaehlt mit, damit ein Test belegen kann, dass das Backend NICHT gefragt
 * wurde -- das ist der ganze Sinn des Werkzeugwegs.
 */
class FakeTools(
    private val antworten: Map<String, String> = emptyMap(),
    private val aufrufAntworten: Map<String, String> = emptyMap(),
    private val liste: List<ToolSpec> = emptyList(),
) : Tools {
    var aufrufe = 0
        private set
    val gelaufen = mutableListOf<ToolCall>()
    val getipptGesehen = mutableListOf<Boolean>()

    override suspend fun handle(utterance: String, getippt: Boolean): String? {
        aufrufe++
        getipptGesehen += getippt
        return antworten[utterance]
    }

    override suspend fun run(call: ToolCall): String {
        gelaufen += call
        return aufrufAntworten[call.name] ?: "Dieses Werkzeug habe ich nicht."
    }

    override fun specs(): List<ToolSpec> = liste
}

/** Liefert vorbereitete Stuecke ueber [antworte] -- Text und Werkzeugaufrufe. */
class StueckBrain(private val stuecke: List<BrainStueck> = emptyList()) : Brain {
    var aufrufe = 0
        private set
    var letzterVerlauf: List<ChatMessage> = emptyList()
        private set
    var letzteWerkzeuge: List<ToolSpec> = emptyList()
        private set

    override fun reply(history: List<ChatMessage>): Flow<String> = flow {
        error("Die Sitzung soll antworte() benutzen")
    }

    override fun antworte(history: List<ChatMessage>, werkzeuge: List<ToolSpec>): Flow<BrainStueck> = flow {
        aufrufe++
        letzterVerlauf = history
        letzteWerkzeuge = werkzeuge
        stuecke.forEach { emit(it) }
    }
}
