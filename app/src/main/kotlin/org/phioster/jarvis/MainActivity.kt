package org.phioster.jarvis

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.phioster.jarvis.brain.ChatMessage
import org.phioster.jarvis.brain.brainFor
import org.phioster.jarvis.data.Settings
import org.phioster.jarvis.session.AssistantSession
import org.phioster.jarvis.session.Messung
import org.phioster.jarvis.session.alsZeile
import org.phioster.jarvis.session.SessionState
import org.phioster.jarvis.stt.AndroidSpeechInput
import org.phioster.jarvis.stt.Recognition
import org.phioster.jarvis.stt.SpeechInput
import org.phioster.jarvis.tts.SystemVoice
import org.phioster.jarvis.tts.Voice
import org.phioster.jarvis.ui.MainScreen
import org.phioster.jarvis.ui.SettingsScreen
import org.phioster.jarvis.ui.theme.JarvisTheme
import org.phioster.jarvis.ui.theme.ThemeState
import org.phioster.jarvis.ui.theme.paletteById

/** Dasselbe Tag wie in VoiceModelInstaller, fuer die Diagnose der Stimmumschaltung. */
private const val VOICE_TAG = "JarvisVoice"

/**
 * Nur im Debug-Build: der Gespraechsverlauf ins Log.
 *
 * Nachgeruestet am 22.08.2026. Ein Wort in einer Antwort passte nicht zum
 * Kontext, und es war nicht zu klaeren, ob sich die Spracherkennung verhoert
 * oder das Modell geirrt hatte -- die App hielt weder das eine noch das andere
 * fest. Erkannter Text und Antwort nebeneinander beantworten genau das.
 * Der Inhalt landet damit im logcat, deshalb ausdruecklich nicht im Release.
 */
private const val CHAT_TAG = "JarvisChat"

private fun protokolliere(verlauf: List<ChatMessage>) {
    if (!BuildConfig.DEBUG) return
    verlauf.forEach { m -> Log.i(CHAT_TAG, "${m.role}: ${m.content}") }
}

/** Liefert einen eingetippten Text als einmalige Aeusserung. */
class TypedInput(private val text: String) : SpeechInput {
    private var served = false
    override fun listen(): Flow<Recognition> = flow {
        if (served) emit(Recognition.Nothing) else {
            served = true
            emit(Recognition.Final(text))
        }
    }
}

// Kein `const`: .trim() ist ein Funktionsaufruf, ein const-Initialisierer
// muesste ein Literal sein.
val SYSTEM_PROMPT = """
Du bist J.A.R.V.I.S., ein gesprochener Assistent.
Antworte kurz, in ganzen Sätzen und so, wie man spricht.
Kein Markdown, keine Aufzählungen, keine Überschriften, keine Emojis.
Keine Einleitungsfloskeln wie "Gerne" oder "Natürlich".
Passe die Länge der Frage an: eine einfache Frage bekommt einen Satz.
Für Rechnen, Maße, Toleranzen, Toleranzmitte, Passungen, Gewinde, Drehzahl, Rauheit, Timer, Wecker und Wetter gibt es Werkzeuge. Nenne solche Werte nie selbst. Fehlt ein passendes Werkzeug, sag, dass du es nicht sicher weißt.
Dein Text wird vorgelesen: schreibe Datumsangaben in Worten (zweiundzwanzigster August statt 22. August) und Zahlen ohne Trennzeichen (66800 statt 66 800).
""".trim()

class MainActivity : ComponentActivity() {

    private lateinit var settings: Settings
    private lateinit var voice: Voice

    private val mic = org.phioster.jarvis.session.MicArbiter()

    // Die jeweils laufende Aufnahme, damit der "FERTIG"-Knopf sie erreicht.
    // Volatile: Knopfdruck und Neuzuweisung passieren beide auf dem
    // Main-Thread, aber ohne Volatile waere das nicht garantiert sichtbar.
    @Volatile private var laufendeAufnahme: AndroidSpeechInput? = null

    // Der Verlauf gehoert zu EINEM Anbieter: nach einem Wechsel beginnt er neu.
    private var letzterAnbieter: org.phioster.jarvis.brain.Provider? = null

    /** Eine Sitzung mit Werkzeugen und dem gemeinsamen Verlauf. */
    private fun neueSitzung(eingabe: SpeechInput, getippt: Boolean): AssistantSession {
        val app = application as JarvisApp
        // Anbieter einmal je Gespraech festhalten: Anschluss und Anzeige muessen zusammenpassen.
        val cfg = settings.brainConfig()
        if (letzterAnbieter != null && letzterAnbieter != cfg.provider) app.verlauf.leeren()
        letzterAnbieter = cfg.provider
        return AssistantSession(
            speech = eingabe,
            brain = brainFor(cfg),
            voice = voice,
            systemPrompt = SYSTEM_PROMPT,
            anbieter = { cfg.provider.label },
            tools = app.tools,
            verlauf = app.verlauf,
            getippt = getippt,
        )
    }

    private val askMic = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { /* Ergebnis wird beim naechsten Druck wirksam */ }

    // Einmal gewaehlt, bleibt die Lese-Freigabe ueber Neustarts erhalten
    // (takePersistableUriPermission); die App liest von dort die Stimme ein.
    private val waehleStimmOrdner = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }.onFailure { Log.w(VOICE_TAG, "Freigabe fuer Stimmen-Ordner nicht dauerhaft", it) }
            settings.stimmOrdner = uri.toString()
            (application as JarvisApp).stimmeNeuEinlesen(ausdruecklich = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        // Vor dem ersten Frame setzen, sonst blitzt die Standardpalette auf.
        ThemeState.palette = paletteById(settings.paletteId)
        voice = SystemVoice(this)

        setContent {
            JarvisTheme {
                var zeigeEinstellungen by remember { mutableStateOf(false) }
                var session by remember { mutableStateOf<AssistantSession?>(null) }

                // Modell-Download und -Initialisierung laufen in JarvisApp,
                // nicht in lifecycleScope: der Download darf nicht abbrechen,
                // nur weil der Nutzer die App zwischenzeitlich verlaesst. Die
                // fertige Stimme kommt hier per StateFlow an; bis dahin bleibt
                // es bei der oben gesetzten System-Stimme.
                val piperVoice by (application as JarvisApp).voice.collectAsState()
                LaunchedEffect(piperVoice) {
                    piperVoice?.let {
                        voice = it
                        Log.i(VOICE_TAG, "Stimmumschaltung: aktive Stimme=${it::class.simpleName}")
                    }
                }

                // Ein einziger Zustandshalter, unabhaengig davon, ob gerade eine
                // Sitzung laeuft. Ein remember im Zweig einer Bedingung waere ein
                // Compose-Fehler.
                val zustand = remember { mutableStateOf<SessionState>(SessionState.Idle) }

                LaunchedEffect(session) {
                    session?.state?.collect {
                        zustand.value = it
                        // Pro Zustandswechsel protokollieren, nicht erst am Ende des
                        // Gespraechs: haengt die Anfrage, endet das Gespraech nie.
                        if (BuildConfig.DEBUG) {
                            when (it) {
                                is SessionState.Thinking ->
                                    Log.i(CHAT_TAG, "verstanden: ${session?.history?.lastOrNull()?.content}")
                                is SessionState.Speaking -> Log.i(CHAT_TAG, "spricht: ${it.sentence}")
                                is SessionState.Failed -> Log.i(CHAT_TAG, "fehlgeschlagen: ${it.message}")
                                else -> Unit
                            }
                        }
                    }
                }

                // Zeiten der letzten Antwort, ueber Gespraeche hinweg sichtbar.
                var letzteMessung by remember { mutableStateOf<Messung?>(null) }
                LaunchedEffect(session) {
                    session?.messung?.collect { m ->
                        if (m != null) {
                            letzteMessung = m
                            Log.i(CHAT_TAG, "zeiten: ${m.alsZeile()}")
                        }
                    }
                }

                // Der Satz des letzten Werkzeugs bleibt stehen, bis die naechste
                // Frage kommt -- zum Ablesen, auch nachdem er gesprochen ist. Eine
                // neue Sitzung beginnt mit null und raeumt ihn damit weg.
                var letztesErgebnis by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(session) {
                    session?.ergebnis?.collect { letztesErgebnis = it }
                }

                val stimmStatus by (application as JarvisApp).stimmStatus.collectAsState()

                if (zeigeEinstellungen) {
                    SettingsScreen(
                        settings = settings,
                        stimmStatus = stimmStatus,
                        onOrdnerWaehlen = { waehleStimmOrdner.launch(null) },
                        onNeuEinlesen = { (application as JarvisApp).stimmeNeuEinlesen(ausdruecklich = true) },
                    ) { zeigeEinstellungen = false }
                } else {
                    MainScreen(
                        state = zustand,
                        onAsk = { frage ->
                            val s = neueSitzung(TypedInput(frage), getippt = true)
                            session = s
                            lifecycleScope.launch {
                                runCatching { s.converse() }
                                    .onFailure { voice.speak(it.message ?: "Etwas ist schiefgelaufen.") }
                                protokolliere(s.history)
                            }
                        },
                        onTalk = {
                            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                                != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                askMic.launch(android.Manifest.permission.RECORD_AUDIO)
                            } else {
                                val eingabe = AndroidSpeechInput(this@MainActivity, mic)
                                laufendeAufnahme = eingabe
                                val s = neueSitzung(eingabe, getippt = false)
                                session = s
                                lifecycleScope.launch {
                                    runCatching { s.converse() }
                                        .onFailure { voice.speak(it.message ?: "Etwas ist schiefgelaufen.") }
                                    protokolliere(s.history)
                                }
                            }
                        },
                        onStopListening = { laufendeAufnahme?.stopListening() },
                        onSettings = { zeigeEinstellungen = true },
                        messung = letzteMessung,
                        ergebnis = letztesErgebnis,
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        // Nur die SystemVoice gehoert der Activity und wird hier aufgeraeumt.
        // Eine PiperVoice-Instanz gehoert JarvisApp (siehe JarvisApp.voice)
        // und ueberlebt die Activity absichtlich -- sie wird nicht hier
        // freigegeben, sonst waere sie nach einer Konfigurationsaenderung
        // (z. B. Drehung) fuer die naechste Activity-Instanz unbrauchbar.
        (voice as? SystemVoice)?.shutdown()
        super.onDestroy()
    }
}
