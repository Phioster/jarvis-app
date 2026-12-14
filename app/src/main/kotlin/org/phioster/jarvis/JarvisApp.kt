package org.phioster.jarvis

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.phioster.jarvis.data.Settings
import org.phioster.jarvis.session.Verlauf
import org.phioster.jarvis.tools.AlarmTool
import org.phioster.jarvis.tools.IntentRouter
import org.phioster.jarvis.tools.TimerTool
import org.phioster.jarvis.tools.ToolBox
import org.phioster.jarvis.tools.ToolRegistry
import org.phioster.jarvis.tools.Tools
import org.phioster.jarvis.tools.WeatherTool
import org.phioster.jarvis.tools.werkstattTools
import org.phioster.jarvis.tools.werkzeugClient
import java.io.File
import org.phioster.jarvis.tts.PiperVoice
import org.phioster.jarvis.tts.StimmStatus
import org.phioster.jarvis.tts.Voice
import org.phioster.jarvis.tts.VoiceModelInstaller

/** Dasselbe Tag wie in VoiceModelInstaller/PiperVoice, fuer die Diagnose der Stimmumschaltung. */
private const val VOICE_TAG = "JarvisVoice"

/**
 * Eigene Application-Klasse mit einem eigenen, langlebigen Coroutine-Scope.
 *
 * Der Modell-Download lief bisher in `lifecycleScope` der MainActivity --
 * der stirbt mit der Activity, sobald der Nutzer die App waehrend des
 * Downloads verlaesst. Beim 108,5-MB-"high"-Modell faellt ein Abbruch
 * mittendrin deutlich staerker ins Gewicht als beim vorigen 60-MB-"medium"-
 * Modell, und genau dieser Fall wurde am Geraet beobachtet: Verzeichnis
 * angelegt, nichts geladen. `appScope` ueberlebt die Activity (er endet erst
 * mit dem Prozess), `SupervisorJob` sorgt dafuer, dass ein Fehler im
 * Download den Scope nicht mit sich reisst.
 */
class JarvisApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Die fertige Piper-Stimme, sobald sie aus dem Stimmen-Ordner eingelesen
     * und initialisiert ist -- null bis dahin. MainActivity sammelt das ein
     * und schaltet um; ohne Piper-Stimme bleibt die System-Stimme aktiv.
     */
    val voice = MutableStateFlow<Voice?>(null)

    /** Fuer die Statuszeile der Einstellungen; null, solange noch geprueft wird. */
    val stimmStatus = MutableStateFlow<StimmStatus?>(null)

    /** Ein Verlauf fuer alle Fragen, gesprochen wie getippt (siehe [Verlauf]). */
    val verlauf = Verlauf(System::currentTimeMillis)

    /**
     * Alle Werkzeuge: die Werkstatt-Rechner laufen ohne Netz, Timer und Wecker
     * ueber die Uhr-App, das Wetter ueber einen freien Wetterdienst.
     */
    val tools: Tools by lazy {
        val settings = Settings(this)
        ToolBox(
            IntentRouter(),
            ToolRegistry(
                werkstattTools() + listOf(
                    TimerTool(this),
                    AlarmTool(this),
                    WeatherTool(werkzeugClient(), { settings.ort }, { settings.koordinaten }),
                ),
            ),
        )
    }

    private val einlesen = Mutex()
    private var geladenerAbdruck: String? = null

    override fun onCreate() {
        super.onCreate()
        stimmeNeuEinlesen()
    }

    /**
     * Prueft den Stimmen-Ordner und laedt die Stimme, wenn sie neu oder
     * getauscht ist. Laeuft im [appScope], damit ein Verlassen der App das
     * Kopieren nicht abbricht; der [Mutex] verhindert zwei Laeufe zugleich.
     */
    fun stimmeNeuEinlesen(ausdruecklich: Boolean = false) {
        appScope.launch {
            einlesen.withLock {
                stimmStatus.value = null
                val ordner = runCatching { Settings(this@JarvisApp).stimmOrdner }.getOrNull()
                val status = VoiceModelInstaller(this@JarvisApp, ordner).ensureInstalled()
                Log.i(VOICE_TAG, "Stimmumschaltung: Status=$status")
                if (status is StimmStatus.Aktiv && (voice.value == null || status.abdruck != geladenerAbdruck)) {
                    // PiperVoice initialisiert ein natives Handle; eine
                    // Java-Ausnahme dabei darf die App nicht mit sich reissen
                    // -- dann bleibt es bei der bisherigen Stimme.
                    // Wache gegen eine Absturzschleife: sherpa-onnx beendet den
                    // Prozess nativ (ohne Java-Ausnahme), wenn ihm Modell oder
                    // Sprachdaten nicht passen. Steht die Wache vom letzten Start
                    // noch fuer genau diese Stimme, wird sie nicht erneut geladen
                    // -- ausser der Nutzer verlangt es in den Einstellungen.
                    val wache = File(filesDir, "voice-laedt")
                    // Die Kennung enthaelt den Installationszeitpunkt der App: eine
                    // neue App-Fassung darf dieselbe Stimme von sich aus erneut versuchen.
                    val kennung = status.abdruck + "#" +
                        runCatching { packageManager.getPackageInfo(packageName, 0).lastUpdateTime }.getOrDefault(0L)
                    if (!ausdruecklich && runCatching { wache.readText() }.getOrNull() == kennung) {
                        Log.w(VOICE_TAG, "Stimmumschaltung: Stimme hat beim letzten Laden den Prozess beendet")
                        stimmStatus.value = StimmStatus.Keine(
                            "Die Stimme hat die App beim letzten Laden beendet. Ordner prüfen, dann neu einlesen.",
                        )
                        return@withLock
                    }
                    runCatching { wache.writeText(kennung) }
                    val alt = voice.value as? PiperVoice
                    val neu = runCatching { PiperVoice(status.verzeichnis) }
                    wache.delete()
                    neu
                        .onSuccess {
                            voice.value = it
                            geladenerAbdruck = status.abdruck
                            Log.i(VOICE_TAG, "Stimmumschaltung: aktive Stimme=${status.name}")
                            // Die alte Stimme nur anhalten, nicht freigeben: ein
                            // laufendes Gespraech haelt sie noch, und ein Freigeben
                            // unter einer laufenden Synthese waere ein nativer
                            // Absturz. Sie bleibt bis zum Prozessende im Speicher.
                            alt?.stop()
                        }
                        .onFailure {
                            Log.e(VOICE_TAG, "PiperVoice-Initialisierung fehlgeschlagen", it)
                            stimmStatus.value = StimmStatus.Keine("Die Stimme ließ sich nicht laden.")
                            return@withLock
                        }
                }
                stimmStatus.value = status
            }
        }
    }
}
