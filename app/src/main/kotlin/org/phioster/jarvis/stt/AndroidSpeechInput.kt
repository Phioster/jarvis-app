package org.phioster.jarvis.stt

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import org.phioster.jarvis.session.MicArbiter

/**
 * Androids Spracherkennung, moeglichst auf dem Geraet.
 *
 * Das Mikrofon wird ueber den [MicArbiter] beansprucht: waehrend die Erkennung
 * laeuft, darf kein anderer Teil der App aufnehmen. Ab Android 10 bekaeme sonst
 * einer von beiden stillschweigend Stille statt Ton.
 */
class AndroidSpeechInput(
    private val context: Context,
    private val mic: MicArbiter,
) : SpeechInput {

    // Wird waehrend listen() gesetzt und in stopListening() gelesen, moeglich
    // von einem anderen Thread aus (Knopfdruck auf dem Main-Thread waehrend
    // der Recognizer-Callback ebenfalls auf dem Main-Thread laeuft, aber ohne
    // Volatile waere die Sichtbarkeit ueber Threads hinweg nicht garantiert).
    @Volatile private var recognizer: SpeechRecognizer? = null

    override fun listen(): Flow<Recognition> = callbackFlow {
        mic.acquire(OWNER)

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        this@AndroidSpeechInput.recognizer = recognizer

        val listener = object : RecognitionListener {
            override fun onPartialResults(partial: Bundle?) {
                partial?.text()?.let { trySend(Recognition.Partial(it)) }
            }

            override fun onResults(results: Bundle?) {
                val text = results?.text()
                trySend(if (text.isNullOrBlank()) Recognition.Nothing else Recognition.Final(text))
                close()
            }

            override fun onError(error: Int) {
                trySend(Recognition.Nothing)
                close()
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }

        // Zwischen acquire() und awaitClose() liegt ein Fenster, in dem eine
        // Ausnahme das Mikrofon dauerhaft belegt liesse: awaitClose waere nie
        // registriert, release() liefe nie, und jeder weitere Versuch scheiterte
        // mit IllegalStateException bis zum App-Neustart. Deshalb hier
        // ausdruecklich freigeben und die Ausnahme weiterreichen.
        try {
            recognizer.setRecognitionListener(listener)
            recognizer.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            )
        } catch (t: Throwable) {
            runCatching { recognizer.destroy() }
            this@AndroidSpeechInput.recognizer = null
            mic.release(OWNER)
            throw t
        }

        awaitClose {
            recognizer.stopListening()
            recognizer.destroy()
            this@AndroidSpeechInput.recognizer = null
            mic.release(OWNER)
        }
    }.flowOn(Dispatchers.Main)

    /**
     * Beendet eine laufende Aufnahme vorzeitig, per Knopfdruck statt ueber
     * die Stille-Erkennung. Ausdruecklich stopListening() und NICHT cancel()
     * oder destroy(): stopListening() beendet nur die Aufnahme und liefert
     * danach noch onResults() mit dem bisher Verstandenen, waehrend cancel()
     * das Ergebnis verwerfen wuerde.
     */
    override fun stopListening() {
        recognizer?.stopListening()
    }

    private fun Bundle.text(): String? =
        getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private companion object {
        const val OWNER = "stt"
    }
}
