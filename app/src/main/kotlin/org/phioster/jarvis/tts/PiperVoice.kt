package org.phioster.jarvis.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import org.phioster.jarvis.BuildConfig
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicLong

/**
 * Piper ueber sherpa-onnx.
 *
 * Klassennamen und Feldnamen sind gegen den sherpa-onnx-Quelltext
 * (kotlin-api/Tts.kt, Version v1.13.5) verifiziert -- sie stimmen mit dem
 * urspruenglichen Entwurf ueberein, bis auf `OfflineTtsVitsModelConfig`, das
 * zusaetzlich ein `dataDir`-Feld fuer das espeak-ng-Datenverzeichnis
 * verlangt (siehe VoiceModelInstaller).
 *
 * NAHTLOSE WIEDERGABE: satzweises "erst synthetisieren, dann abspielen" (die
 * urspruengliche Fassung) legt zwischen zwei Saetzen eine Stille in Hoehe der
 * Synthesezeit des naechsten Satzes -- Satz N+1 faengt ja erst an zu
 * synthetisieren, wenn Satz N fertig gesprochen ist. Ein neuer AudioTrack pro
 * Satz (anlegen, ersten Puffer fuellen, HAL-Anlauf) vergroessert diese Luecke
 * zusaetzlich. Der Umbau trennt beides:
 *  - EIN AudioTrack im Streaming-Betrieb bleibt ueber die ganze Sitzung
 *    bestehen statt pro Satz neu zu entstehen.
 *  - Erzeugen (Synthese) und Abspielen laufen in getrennten Coroutinen,
 *    verbunden ueber einen kleinen Kanal: waehrend Satz N spielt,
 *    synthetisiert die Erzeuger-Seite schon Satz N+1. Die Luecke
 *    verschwindet, weil sie mit Wiedergabezeit ueberlappt statt ihr zu
 *    folgen.
 *
 * SYNTHESE SERIALISIERT (dritter Anlauf, erste Ebene): Seit [speak] sofort
 * zurueckkehrt und nur noch einreiht, kann der Aufrufer mehrere Saetze kurz
 * hintereinander einreihen, bevor der erste geklungen hat. Mit einer
 * scope.async-Coroutine PRO Satz liefen davon mehrere GLEICHZEITIG auf
 * Dispatchers.Default und konkurrierten um dieselben CPU-Kerne. Am Geraet
 * gemessener Echtzeitfaktor (Synthesedauer / Audiolaenge), aus dem
 * synth-Log:
 *
 *     frueher (sequenziell):    0,62  0,62  0,62  0,62
 *     jetzt   (voller Vorlauf): 0,76  1,04  1,12  1,02  0,74
 *
 * Die Thread-IDs in denselben Logzeilen waren 16404/16405/16406 -- drei
 * verschiedene Threads, also echte Parallelitaet, kein Messfehler. Ein RTF
 * ueber 1,0 heisst: die Synthese ist langsamer als das Sprechen -- das war
 * die vom Nutzer gemeldete kleine Pause. Mehr Parallelitaet haette das nicht
 * behoben, der Engpass ist die CPU, nicht die Reihenfolge. Der Vorlauf
 * bleibt trotzdem erhalten: [speak] legt den Satztext nur noch in
 * [textChannel]; eine einzelne Erzeuger-Coroutine ([synthesisJob], auf einem
 * mit limitedParallelism(1) fest auf einen Thread begrenzten Dispatcher)
 * liest ihn der Reihe nach heraus, synthetisiert und reicht das Ergebnis an
 * den bestehenden PCM-Kanal weiter. Damit laeuft strukturell -- nicht nur
 * zufaellig durch Terminverhalten -- nie mehr als ein tts.generate()
 * gleichzeitig, und die Satzreihenfolge bleibt erhalten, weil Channel.send/
 * receive FIFO ist.
 *
 * ANZEIGE FOLGT DER TATSAECHLICHEN WIEDERGABEPOSITION (dritter Anlauf,
 * zweite Ebene): [speaking] wurde zweimal zu frueh gesetzt -- erst beim
 * Einreihen, dann (nach dem vorigen Umbau) beim Start von at.write(). Beides
 * ist zu frueh, denn AudioTrack.write() im Modus MODE_STREAM kehrt zurueck,
 * sobald die Daten im GERAETEPUFFER angenommen sind, nicht wenn sie zu
 * hoeren sind -- die Anzeige lief dem Lautsprecher voraus. Der einzige Wert,
 * der wirklich "gerade hoerbar" bedeutet, ist AudioTrack.getPlaybackHead
 * Position(). Deshalb: die Abspiel-Coroutine merkt sich pro Satz nur noch
 * das Frame-Intervall, das er im Track belegt ([segments]); eine eigene
 * Ueberwachungs-Coroutine ([monitorJob]) pollt alle 100 ms die tatsaechliche
 * Position und setzt [speaking] auf den Satz, dessen Intervall sie gerade
 * enthaelt.
 */
class PiperVoice(private val modelDir: File) : Voice {

    private var letzterMitschnitt = 0L

    /**
     * Nur in der Testfassung: legt den Ton der letzten Antwort als rohes PCM
     * (16 Bit, mono, Abtastrate der Stimme) und den Text dazu im privaten
     * App-Ordner ab. So laesst sich genau das, was die App erzeugt hat, mit
     * einer Probe ausserhalb der App vergleichen. Saetze einer Antwort werden
     * angehaengt; nach zehn Sekunden Pause beginnt die Datei neu.
     */
    private fun mitschnitt(text: String, pcm: ShortArray) {
        runCatching {
            val ordner = modelDir.parentFile ?: return
            val ton = File(ordner, "letzter-ton.pcm")
            val worte = File(ordner, "letzter-ton.txt")
            val jetzt = System.currentTimeMillis()
            if (jetzt - letzterMitschnitt > 10_000) { ton.delete(); worte.delete() }
            letzterMitschnitt = jetzt
            val bytes = java.nio.ByteBuffer.allocate(pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            pcm.forEach { bytes.putShort(it) }
            java.io.FileOutputStream(ton, true).use { it.write(bytes.array()) }
            worte.appendText(text + "\n")
        }
    }


    // Die Sprech-Einstellungen gehoeren zur Stimme und stehen in ihrer
    // Begleitdatei; sherpa-onnx liest diese Datei nicht selbst.
    private val skalen = leseSkalen(
        runCatching { File(modelDir, "model.onnx.json").readText() }.getOrDefault(""),
    ).also { Log.i(TAG, "Skalen: $it") }

    private val tts = OfflineTts(
        config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = File(modelDir, "model.onnx").absolutePath,
                    tokens = File(modelDir, "tokens.txt").absolutePath,
                    dataDir = File(modelDir, "espeak-ng-data").absolutePath,
                    noiseScale = skalen.noiseScale,
                    noiseScaleW = skalen.noiseW,
                    lengthScale = sprechLaenge(skalen),
                ),
                // 4 statt 2: erster Satz 1,26 s statt 1,62 s (gemessen 22.10.).
                numThreads = 4,
            ),
        ),
        // assetManager bleibt auf dem Default null: die Dateien liegen im
        // Dateisystem (context.filesDir), nicht in den App-Assets. sherpa-onnx
        // waehlt dafuer intern den Datei- statt den Asset-Lader.
    )

    // Kommt vom Modell, nicht mehr pro Satz aus dem erzeugten Audio: der
    // AudioTrack wird jetzt einmalig angelegt und braucht die Abtastrate,
    // bevor der erste Satz ueberhaupt synthetisiert ist.
    private val sampleRate = tts.sampleRate()

    // Eigener Scope statt des Aufrufer-Scopes: Erzeuger-, Abspieler- und
    // Ueberwachungs-Coroutine muessen unabhaengig von der Lebensdauer eines
    // einzelnen speak()-Aufrufs weiterlaufen -- und gezielt von stop()
    // abgebrochen werden koennen, ohne den Aufrufer (die Sitzung) mit
    // abzubrechen.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Genau ein Thread fuer die Synthese -- strukturelle Absicherung
    // zusaetzlich zur Kanal-Serialisierung selbst (siehe Klassenkommentar).
    private val synthDispatcher = Dispatchers.Default.limitedParallelism(1)

    /** Ein eingereihter Satz, noch nicht synthetisiert. */
    private class SentenceRequest(val text: String, val done: CompletableDeferred<Unit>)

    /** Eine Satz-PCM-Ladung mit dem Satztext, der sie erzeugt hat. */
    private class PcmChunk(val text: String, val pcm: ShortArray, val done: CompletableDeferred<Unit>)

    /** Das Frame-Intervall [start, ende), das ein Satz im AudioTrack belegt. */
    private class Segment(val text: String, val start: Long, val end: Long)

    @Volatile private var track: AudioTrack? = null
    @Volatile private var textChannel: Channel<SentenceRequest>? = null
    @Volatile private var pcmChannel: Channel<PcmChunk>? = null
    @Volatile private var synthesisJob: Job? = null
    @Volatile private var playbackJob: Job? = null
    @Volatile private var monitorJob: Job? = null

    // Der Deferred des zuletzt eingereihten Satzes: awaitDone() wartet
    // darauf, dass er synthetisiert UND tatsaechlich in den Track
    // geschrieben ist (siehe playbackJob), bevor es framesWritten als Ziel
    // fuer die Wiedergabeposition liest.
    @Volatile private var lastEnqueued: CompletableDeferred<Unit>? = null

    // Insgesamt in den Track geschriebene Frames (16-Bit-Mono: 1 Short = 1
    // Frame), seit dem letzten stop(). Wird ausschliesslich von playbackJob
    // erhoeht -- dort laeuft immer nur eine Coroutine, also ohne
    // zusaetzliche Synchronisierung sicher.
    private val framesWritten = AtomicLong(0)

    // Die rohe Geraeteposition (playbackHeadPosition, vorzeichenlos
    // behandelt), die framesWritten == 0 entspricht. Wird in stop() nach
    // flush() neu gesetzt, siehe dort.
    private val posBase = AtomicLong(0)

    // Ein Segment pro geschriebenem Satz, in Schreibreihenfolge. Schreiber
    // ist ausschliesslich playbackJob (addLast), Leser ausschliesslich
    // monitorJob (peekFirst/pollFirst) -- ConcurrentLinkedDeque ist fuer
    // genau dieses Erzeuger/Verbraucher-Muster ohne Sperre threadsicher.
    private val segments = ConcurrentLinkedDeque<Segment>()

    private val _speaking = MutableStateFlow<String?>(null)
    override val speaking: StateFlow<String?> = _speaking.asStateFlow()

    private val pipelineLock = Any()

    /** playbackHeadPosition ist ein 32-Bit-Register und kann ueberlaufen; als vorzeichenlos lesen. */
    private fun rawHeadPosition(t: AudioTrack): Long =
        t.playbackHeadPosition.toLong() and 0xFFFFFFFFL

    /** Wiedergabeposition relativ zu posBase, also seit dem letzten stop(). */
    private fun monotonicPosition(t: AudioTrack): Long = rawHeadPosition(t) - posBase.get()

    /** Legt Track, Kanaele und die drei Coroutinen bei Bedarf an bzw. neu an. */
    private fun ensurePipeline(): Channel<SentenceRequest> = synchronized(pipelineLock) {
        textChannel?.let { existing ->
            if (synthesisJob?.isActive == true && playbackJob?.isActive == true && monitorJob?.isActive == true) {
                return existing
            }
            // Eine der drei Coroutinen ist unerwartet beendet (z. B. eine
            // Ausnahme beim Schreiben) -- die uebrigen gezielt mit abbrechen
            // und die verwaisten Kanaele schliessen, statt sie
            // stillschweigend zu ersetzen.
            synthesisJob?.cancel()
            playbackJob?.cancel()
            monitorJob?.cancel()
            existing.close()
            pcmChannel?.close()
        }

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )

        val at = track ?: AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    // USAGE_ASSISTANT, nicht USAGE_VOICE_COMMUNICATION: letzteres routet auf
                    // den Hoermuschel-Lautsprecher wie bei einem Telefonat. Fuer das
                    // Unterbrechen in Meilenstein 2 braucht die Echounterdrueckung zwar ein
                    // Referenzsignal ueber den Kommunikationspfad -- das wird dort gezielt
                    // umgeschaltet, statt hier dauerhaft falsch zu routen.
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            // Ein Vielfaches des Minimums als Reserve, damit der Erzeuger etwas
            // vorauslaufen kann, ohne dass write() staendig blockiert.
            .setBufferSizeInBytes(minBuf * 4)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { track = it }

        if (at.playState != AudioTrack.PLAYSTATE_PLAYING) at.play()

        val pcm = Channel<PcmChunk>(capacity = 2)
        pcmChannel = pcm

        // Unbegrenzt: das Einreihen von Text darf niemals blockieren, sonst
        // waere speak() nicht mehr sofort zurueck. Text ist winzig, ein
        // grosser Vorrat kostet praktisch nichts.
        val text = Channel<SentenceRequest>(capacity = Channel.UNLIMITED)
        textChannel = text

        // Erzeuger-Coroutine: liest Saetze streng der Reihe nach (Channel
        // ist FIFO) und synthetisiert sie -- auf synthDispatcher laeuft
        // niemals mehr als eine gleichzeitig, siehe Klassenkommentar.
        synthesisJob = scope.launch(synthDispatcher) {
            for (req in text) {
                val genStart = System.currentTimeMillis()
                // fuerDieStimme() nur hier: der angezeigte Text (PcmChunk.text, speaking)
                // bleibt der urspruengliche -- auf dem Bildschirm soll "Cloud"
                // stehen, nicht "Klaud".
                val fuerStimme = fuerDieStimme(req.text)
                val audio = tts.generate(text = fuerStimme, sid = 0, speed = 1.0f)
                val genMs = System.currentTimeMillis() - genStart
                val samples = audio.samples
                if (samples.isEmpty()) {
                    req.done.complete(Unit)
                    continue
                }

                val audioMs = samples.size * 1000L / sampleRate
                val rtf = genMs.toDouble() / audioMs.toDouble()
                Log.i(
                    TAG,
                    "synth: ${req.text.length} Zeichen, ${genMs}ms fuer ${audioMs}ms Audio, RTF=${"%.2f".format(rtf)}",
                )

                val pcmArray = mitSatzpause(
                    ShortArray(samples.size) { i ->
                        (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    },
                    sampleRate,
                )
                if (BuildConfig.DEBUG) mitschnitt(fuerStimme, pcmArray)
                // send() statt trySend(): der Kanal hat absichtlich nur wenig
                // Kapazitaet, damit die Synthese der Wiedergabe nicht beliebig
                // weit vorauslaeuft. Haengt die Wiedergabe hinterher, wartet
                // send() kurz -- das ist Teil der gewollten Bremse.
                pcm.send(PcmChunk(req.text, pcmArray, req.done))
            }
        }

        // Abspieler-Coroutine: schreibt jeden Satz in den Track und merkt
        // sich vorher das Frame-Intervall, das er dabei belegt -- die
        // Ueberwachungs-Coroutine ordnet die tatsaechliche Wiedergabeposition
        // spaeter diesem Intervall zu.
        playbackJob = scope.launch {
            for (chunk in pcm) {
                val start = framesWritten.get()
                val end = start + chunk.pcm.size
                segments.addLast(Segment(chunk.text, start, end))
                runCatching { at.write(chunk.pcm, 0, chunk.pcm.size) }
                framesWritten.set(end)
                chunk.done.complete(Unit)
            }
        }

        // Ueberwachungs-Coroutine: die einzige Stelle, die [speaking]
        // setzt. Segmente sind lueckenlos aneinandergereiht (Segment N
        // endet, wo Segment N+1 beginnt), darum reicht es, laengst
        // gespielte Segmente vom Kopf zu entfernen und den Text des
        // verbleibenden ersten Segments zu melden -- ist keins mehr da, ist
        // gerade nichts hoerbar.
        monitorJob = scope.launch {
            while (true) {
                delay(100)
                val current = track ?: continue
                val pos = monotonicPosition(current)
                while (true) {
                    val seg = segments.peekFirst() ?: break
                    if (pos >= seg.end) segments.pollFirst() else break
                }
                _speaking.value = segments.peekFirst()?.text
            }
        }

        text
    }

    override suspend fun speak(sentence: String) = withContext(Dispatchers.Default) {
        // withContext(Dispatchers.Default) hier nur, damit auch das Anlegen
        // des AudioTrack (ensurePipeline) nicht auf dem Thread des Aufrufers
        // laeuft -- die eigentliche Synthese laeuft ohnehin unabhaengig
        // davon auf synthDispatcher.
        val text = ensurePipeline()

        // Der Deferred wird erst vollstaendig, wenn playbackJob diesen Satz
        // tatsaechlich geschrieben hat (siehe dort) -- nicht schon, wenn die
        // Synthese fertig ist. awaitDone() braucht genau das.
        val done = CompletableDeferred<Unit>()
        lastEnqueued = done
        // speak() reiht nur noch ein und kehrt sofort zurueck -- das gibt
        // der Synthese maximalen Vorlauf. Welcher Satz gerade tatsaechlich
        // zu hoeren ist, meldet [speaking].
        text.send(SentenceRequest(sentence, done))
    }

    override suspend fun awaitDone() {
        val at = track ?: return
        // Wartet, bis der zuletzt eingereihte Satz synthetisiert und
        // geschrieben ist -- join() statt await(), damit ein Abbruch (z. B.
        // durch stop(), siehe dort) nicht mit einer CancellationException
        // nach aussen dringt.
        lastEnqueued?.join()

        // Warten, bis die Hardware auch das zuletzt Geschriebene tatsaechlich
        // ausgespielt hat: write() blockiert nur, bis im Geraetepuffer Platz
        // ist, nicht bis der Ton erklungen ist. Die Obergrenze richtet sich
        // nach dem noch ausstehenden Rest statt nach der gesamten Sitzung,
        // sonst wuechse sie ueber viele Gespraechsrunden hinweg unnoetig an.
        val ziel = framesWritten.get()
        val start = System.currentTimeMillis()
        val restFrames = (ziel - monotonicPosition(at)).coerceAtLeast(0)
        val maxWarten = restFrames * 1000L / sampleRate + 500
        while (monotonicPosition(at) < ziel &&
            at.playState == AudioTrack.PLAYSTATE_PLAYING &&
            System.currentTimeMillis() - start < maxWarten
        ) {
            delay(20)
        }
    }

    override fun stop() {
        synchronized(pipelineLock) {
            synthesisJob?.cancel()
            playbackJob?.cancel()
            monitorJob?.cancel()
            textChannel?.close()
            pcmChannel?.close()
            textChannel = null
            pcmChannel = null
            synthesisJob = null
            playbackJob = null
            monitorJob = null
            // Ein wartender awaitDone() (in der Praxis nicht gleichzeitig
            // mit stop() erwartet) soll nicht ewig haengen bleiben.
            lastEnqueued?.cancel()
            lastEnqueued = null
            segments.clear()
            // Ein Abbruch heisst: nichts ist mehr hoerbar.
            _speaking.value = null
            track?.let { t ->
                runCatching { t.pause(); t.flush() }
                // Zaehler, Abschnittsliste und Basis-Offset gemeinsam
                // konsistent zuruecksetzen: framesWritten faengt wieder bei 0
                // an (die Abschnittsliste ist ja gerade geleert worden), und
                // posBase wird auf die tatsaechliche Geraeteposition NACH
                // flush() gelegt -- ob flush() sie auf 0 zuruecksetzt oder
                // beim alten Wert weiterzaehlt, ist je nach Android-Version
                // unterschiedlich dokumentiert. So zeigt framesWritten == 0
                // in jedem Fall exakt auf die aktuelle Geraeteposition,
                // unabhaengig davon, welches der beiden Verhalten zutrifft.
                val raw = runCatching { rawHeadPosition(t) }.getOrDefault(0L)
                posBase.set(raw)
                framesWritten.set(0)
            }
        }
    }

    /**
     * Gibt das native sherpa-onnx-Handle frei. Kein Teil von [Voice] -- die
     * Schnittstelle bleibt unveraendert. MainActivity ruft das gezielt per
     * Typpruefung in onDestroy auf.
     */
    fun release() {
        scope.cancel()
        track?.runCatching { pause(); flush(); release() }
        track = null
        textChannel = null
        pcmChannel = null
        synthesisJob = null
        playbackJob = null
        monitorJob = null
        segments.clear()
        tts.release()
    }

    private companion object {
        const val TAG = "JarvisVoice"
    }
}
