package org.phioster.jarvis.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Androids eingebaute Stimme. Dient als Notnagel, solange das Piper-Modell
 * fehlt — und als Rueckfall, wenn der Download scheitert.
 */
class SystemVoice(context: Context) : Voice {

    private val counter = AtomicInteger(0)
    private var ready = false

    private val _speaking = MutableStateFlow<String?>(null)
    override val speaking: StateFlow<String?> = _speaking.asStateFlow()

    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
    }.apply { language = Locale.GERMAN }

    // Blockiert ohnehin bis zum Satzende (siehe speak) -- "beginnt zu
    // klingen" und "ist fertig gesprochen" fallen hier zusammen, deshalb
    // genuegt es, [speaking] direkt um den blockierenden Aufruf herum zu
    // setzen und wieder zurueckzusetzen.
    override suspend fun speak(sentence: String) = suspendCancellableCoroutine { cont ->
        val id = "jarvis-${counter.incrementAndGet()}"

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == id && cont.isActive) {
                    _speaking.value = null
                    cont.resume(Unit)
                }
            }
            @Deprecated("Von der Plattform vorgegeben")
            override fun onError(utteranceId: String?) {
                if (utteranceId == id && cont.isActive) {
                    _speaking.value = null
                    cont.resume(Unit)
                }
            }
        })

        cont.invokeOnCancellation {
            _speaking.value = null
            tts.stop()
        }
        _speaking.value = sentence
        tts.speak(sentence, TextToSpeech.QUEUE_ADD, null, id)
    }

    override fun stop() {
        tts.stop()
        _speaking.value = null
    }

    // Leere Standardimplementierung: SystemVoice.speak() blockiert ohnehin
    // bis zum Satzende, es gibt also nie etwas nachzuholen.
    override suspend fun awaitDone() = Unit

    fun shutdown() {
        tts.shutdown()
    }
}
