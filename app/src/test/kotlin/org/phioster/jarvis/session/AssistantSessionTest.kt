package org.phioster.jarvis.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.phioster.jarvis.brain.Role
import org.phioster.jarvis.fakes.FailingBrain
import org.phioster.jarvis.fakes.FlakyBrain
import org.phioster.jarvis.fakes.FakeBrain
import org.phioster.jarvis.fakes.FakeSpeechInput
import org.phioster.jarvis.fakes.FakeVoice
import org.phioster.jarvis.stt.Recognition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantSessionTest {

    private fun session(
        utterances: MutableList<List<Recognition>>,
        chunks: List<String>,
        voice: FakeVoice = FakeVoice(),
        brain: FakeBrain = FakeBrain(chunks),
    ) = Triple(
        AssistantSession(
            speech = FakeSpeechInput(utterances),
            brain = brain,
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        ),
        voice,
        brain,
    )

    @Test
    fun spricht_die_antwort_satzweise() = runTest {
        val (s, voice, _) = session(
            utterances = mutableListOf(listOf(Recognition.Final("Hallo"))),
            chunks = listOf("Guten ", "Abend. ", "Wie geht es dir?"),
        )
        s.converse()
        assertEquals(listOf("Guten Abend.", "Wie geht es dir?"), voice.spoken)
    }

    @Test
    fun endet_im_zustand_idle() = runTest {
        val (s, _, _) = session(
            utterances = mutableListOf(listOf(Recognition.Final("Hallo"))),
            chunks = listOf("Ja."),
        )
        s.converse()
        assertEquals(SessionState.Idle, s.state.value)
    }

    @Test
    fun gespraech_bleibt_fuer_nachfragen_offen() = runTest {
        val (s, voice, _) = session(
            utterances = mutableListOf(
                listOf(Recognition.Final("Hallo")),
                listOf(Recognition.Final("Und weiter?")),
            ),
            chunks = listOf("Ja. "),
        )
        s.converse()
        // Zwei Durchgaenge, also zweimal dieselbe Antwort.
        assertEquals(listOf("Ja.", "Ja."), voice.spoken)
    }

    @Test
    fun verlauf_enthaelt_frage_und_antwort() = runTest {
        val (s, _, _) = session(
            utterances = mutableListOf(listOf(Recognition.Final("Wie spät?"))),
            chunks = listOf("Kurz nach drei."),
        )
        s.converse()
        assertEquals(2, s.history.size)
        assertEquals(Role.USER, s.history[0].role)
        assertEquals("Wie spät?", s.history[0].content)
        assertEquals(Role.ASSISTANT, s.history[1].role)
        assertEquals("Kurz nach drei.", s.history[1].content)
    }

    @Test
    fun systemprompt_steht_vorn_und_ist_nicht_im_verlauf() = runTest {
        val (s, _, brain) = session(
            utterances = mutableListOf(listOf(Recognition.Final("Hi"))),
            chunks = listOf("Hallo."),
        )
        s.converse()
        assertEquals(Role.SYSTEM, brain.lastHistory[0].role)
        assertEquals("Du bist Jarvis.", brain.lastHistory[0].content)
        assertEquals(0, s.history.count { it.role == Role.SYSTEM })
    }

    @Test
    fun fragt_einmal_nach_wenn_er_nichts_versteht() = runTest {
        val voice = FakeVoice()
        val s = AssistantSession(
            speech = FakeSpeechInput(
                mutableListOf(
                    listOf(Recognition.Nothing),
                    listOf(Recognition.Final("Jetzt aber")),
                )
            ),
            brain = FakeBrain(listOf("Verstanden. ")),
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        assertEquals(listOf("Wie bitte?", "Verstanden."), voice.spoken)
    }

    @Test
    fun gibt_nach_der_zweiten_stille_auf() = runTest {
        val voice = FakeVoice()
        val s = AssistantSession(
            speech = FakeSpeechInput(
                mutableListOf(listOf(Recognition.Nothing), listOf(Recognition.Nothing))
            ),
            brain = FakeBrain(listOf("wird nie gesprochen")),
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        assertEquals(listOf("Wie bitte?"), voice.spoken)
        assertEquals(SessionState.Idle, s.state.value)
    }

    @Test
    fun verlauf_wird_auf_zehn_wortwechsel_begrenzt() = runTest {
        val utterances = MutableList(12) { listOf<Recognition>(Recognition.Final("Frage $it")) }
        val (s, _, _) = session(utterances = utterances, chunks = listOf("Antwort. "))
        s.converse()
        // 10 Wortwechsel = 20 Nachrichten
        assertEquals(20, s.history.size)
        assertEquals("Frage 2", s.history[0].content)
    }

    @Test
    fun teilergebnisse_landen_im_zustand() = runTest {
        val gesehen = mutableListOf<String>()
        val (s, _, _) = session(
            utterances = mutableListOf(
                listOf(
                    Recognition.Partial("Wie"),
                    Recognition.Partial("Wie spät"),
                    Recognition.Final("Wie spät ist es"),
                ),
            ),
            chunks = listOf("Drei."),
        )

        val job = launch {
            s.state.collect { st ->
                if (st is SessionState.Listening && st.partial.isNotEmpty()) gesehen += st.partial
            }
        }
        s.converse()
        job.cancel()

        assertEquals(listOf("Wie", "Wie spät"), gesehen.distinct())
    }

    @Test
    fun zustand_speaking_folgt_der_stimme_nicht_der_aufrufschleife() = runTest {
        val gesehen = mutableListOf<String>()
        val (s, voice, _) = session(
            utterances = mutableListOf(listOf(Recognition.Final("Hallo"))),
            chunks = listOf("Guten ", "Abend. ", "Wie geht es dir?"),
        )

        val job = launch {
            s.state.collect { st ->
                if (st is SessionState.Speaking) gesehen += st.sentence
            }
        }
        s.converse()
        job.cancel()

        // Die im Zustand beobachteten Speaking-Werte muessen genau den
        // Saetzen entsprechen, die FakeVoice als "hoerbar" gemeldet hat
        // (voice.speaking) -- in derselben Reihenfolge, nicht der
        // Reihenfolge, in der respond() sie nur eingereiht hat.
        assertEquals(voice.spoken, gesehen.distinct())
    }

    @Test
    fun lange_aeusserung_im_nachfrage_fenster_wird_nicht_abgeschnitten() = runTest {
        val voice = FakeVoice()
        val s = AssistantSession(
            speech = FakeSpeechInput(
                mutableListOf(
                    listOf(Recognition.Final("Hallo")),
                    // Abstand zwischen den Elementen (4s) ist einzeln unter,
                    // aber in Summe (8s) deutlich ueber followUpWindowMs (6s).
                    // Das erste Partial faellt trotzdem in dieses Fenster und
                    // muss das Zeitlimit fuer den Rest der Aeusserung fallen
                    // lassen.
                    listOf(
                        Recognition.Partial("Also"),
                        Recognition.Partial("Also ich wollte"),
                        Recognition.Final("Also ich wollte dir noch etwas sagen"),
                    ),
                ),
                delayBetweenMs = 4_000L,
            ),
            brain = FakeBrain(listOf("Verstanden. ")),
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        // Zwei Antworten belegen, dass das zweite (lange) Final trotz
        // Ueberschreitung von followUpWindowMs verarbeitet wurde -- ein
        // Abbruch mitten im Satz haette hier nur eine Antwort ergeben.
        assertEquals(listOf("Verstanden.", "Verstanden."), voice.spoken)
    }

    @Test
    fun stille_im_nachfrage_fenster_beendet_weiterhin() = runTest {
        val voice = FakeVoice()
        val s = AssistantSession(
            speech = FakeSpeechInput(
                mutableListOf(
                    listOf(Recognition.Final("Hallo")),
                    // Kommt erst weit nach Ablauf von followUpWindowMs (6s) an --
                    // im Fenster selbst also "gar nichts". Der Zeitgeber muss
                    // vorher auslösen und die Sammelschleife abbrechen.
                    listOf(Recognition.Nothing),
                ),
                delayBetweenMs = 10_000L,
            ),
            brain = FakeBrain(listOf("Verstanden. ")),
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        assertEquals(listOf("Verstanden."), voice.spoken)
        assertEquals(SessionState.Idle, s.state.value)
    }

    /**
     * Scheitert der Dienst, darf die Sitzung nicht stumm nach Idle zurueckfallen:
     * der Fehler wird gesprochen UND bleibt als Zustand stehen, damit die
     * Oberflaeche ihn zeigen kann. Genau das fehlte am 22.08.2026 -- die App sah
     * aus, als sei einfach nichts passiert.
     */
    @Test
    fun ein_dienstfehler_wird_gesagt_und_bleibt_sichtbar() = runTest {
        val voice = FakeVoice()
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = FailingBrain(java.io.IOException("Der Dienst antwortet nicht, Fehler 404.")),
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        assertEquals(
            SessionState.Failed("Der Dienst antwortet nicht, Fehler 404."),
            s.state.value,
        )
        assertEquals(listOf("Der Dienst antwortet nicht, Fehler 404."), voice.spoken)
    }

    /** Ein Fehler ohne eigenen Text darf nicht als leerer Satz enden. */
    @Test
    fun ein_fehler_ohne_text_bekommt_einen_satz() = runTest {
        val voice = FakeVoice()
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = FailingBrain(RuntimeException()),
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        val zustand = s.state.value
        assertTrue(zustand is SessionState.Failed && zustand.message.isNotBlank())
        assertEquals(1, voice.spoken.size)
    }

    /**
     * Antwortet der Dienst mit nichts -- etwa weil er gar nicht streamt, sondern
     * eine gewoehnliche JSON-Antwort schickt, die der SSE-Leser nicht sieht --
     * darf die App nicht einfach schweigen. Ein leeres Ergebnis ist ein
     * Fehlschlag, kein Gespraechsbeitrag.
     */
    @Test
    fun eine_leere_antwort_ist_ein_fehlschlag() = runTest {
        val (s, voice, _) = session(
            utterances = mutableListOf(listOf(Recognition.Final("Hallo"))),
            chunks = emptyList(),
        )
        s.converse()
        val zustand = s.state.value
        assertTrue(zustand is SessionState.Failed && zustand.message.isNotBlank())
        assertEquals(1, voice.spoken.size)
        assertEquals(emptyList(), s.history.filter { it.role == Role.ASSISTANT })
    }

    /**
     * Groqs compound-mini bricht den Strom nach den Suchergebnissen gelegentlich
     * ab, ohne Inhalt zu senden -- gemessen: drei von fuenf Anfragen. Der Nutzer
     * soll deswegen nicht dreimal fragen muessen: ein zweiter Versuch gehoert in
     * die App, nicht in seinen Mund.
     */
    @Test
    fun eine_leere_antwort_wird_einmal_wiederholt() = runTest {
        val voice = FakeVoice()
        val brain = FlakyBrain(mutableListOf(emptyList(), listOf("Sechsundsechzigtausend Euro.")))
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Was kostet ein Bitcoin?")))),
            brain = brain,
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        assertEquals(2, brain.aufrufe)
        assertEquals(listOf("Sechsundsechzigtausend Euro."), voice.spoken)
        assertEquals(SessionState.Idle, s.state.value)
    }

    /** Zweimal nichts ist ein Fehlschlag -- nicht endlos weiterversuchen. */
    @Test
    fun nach_dem_zweiten_leeren_versuch_ist_schluss() = runTest {
        val voice = FakeVoice()
        val brain = FlakyBrain(mutableListOf(emptyList(), emptyList()))
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = brain,
            voice = voice,
            systemPrompt = "Du bist Jarvis.",
        )
        s.converse()
        assertEquals(2, brain.aufrufe)
        val zustand = s.state.value
        assertTrue(zustand is SessionState.Failed && zustand.message.isNotBlank())
    }

    // --- Zeitmessung: Grundlage fuer den Vergleich der Anbieter ---

    private fun uhr(): () -> Long {
        var t = 0L
        return { t += 100; t }
    }

    @Test
    fun messung_haelt_anbieter_und_zeit_bis_zum_ersten_text_fest() = runTest {
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = FakeBrain(listOf("Guten Abend. ", "Sir.")),
            voice = FakeVoice(),
            systemPrompt = "Du bist Jarvis.",
            anbieter = { "Groq" },
            uhr = uhr(),
        )
        s.converse()
        val m = s.messung.value!!
        assertEquals("Groq", m.anbieter)
        assertTrue(m.bisTextMs > 0, "bisTextMs=${m.bisTextMs}")
    }

    @Test
    fun messung_haelt_zeit_bis_zum_ersten_ton_fest() = runTest {
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = FakeBrain(listOf("Guten Abend. ", "Sir.")),
            voice = FakeVoice(),
            systemPrompt = "Du bist Jarvis.",
            uhr = uhr(),
        )
        s.converse()
        val m = s.messung.value!!
        assertTrue(m.bisTonMs != null && m.bisTonMs!! >= m.bisTextMs, "messung=$m")
    }

    @Test
    fun leere_stuecke_zaehlen_nicht_als_erster_text() = runTest {
        val zeiten = uhr()
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = FakeBrain(listOf("", " ", "Ja.")),
            voice = FakeVoice(),
            systemPrompt = "Du bist Jarvis.",
            uhr = zeiten,
        )
        s.converse()
        // Start = 100, erster nichtleerer Text frühestens beim zweiten Uhr-Aufruf.
        assertTrue(s.messung.value!!.bisTextMs >= 100)
    }

    @Test
    fun ohne_antwort_gibt_es_keine_messung() = runTest {
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = FailingBrain(IllegalStateException("kaputt")),
            voice = FakeVoice(),
            systemPrompt = "Du bist Jarvis.",
            uhr = uhr(),
        )
        s.converse()
        assertEquals(null, s.messung.value)
    }

    @Test
    fun messung_als_zeile_nennt_anbieter_und_sekunden() {
        assertEquals("Claude · Text 0,6 s · Ton 1,4 s", Messung("Claude", 640, 1449).alsZeile())
        assertEquals("Groq · Text 0,3 s", Messung("Groq", 251, null).alsZeile())
        assertEquals("Text 12,0 s", Messung("", 12000, null).alsZeile())
    }

    @Test
    fun messung_zaehlt_einen_leeren_ersten_versuch_mit() = runTest {
        // Uhr: jeder Aufruf +100. Ein leerer erster Versuch kostet mindestens einen
        // weiteren Aufruf nicht -- deshalb zaehlt hier eine Uhr, die pro Brain-Aufruf springt.
        var t = 0L
        val brain = FlakyBrain(mutableListOf(emptyList(), listOf("Ja.")))
        val s = AssistantSession(
            speech = FakeSpeechInput(mutableListOf(listOf(Recognition.Final("Hallo")))),
            brain = brain,
            voice = FakeVoice(),
            systemPrompt = "Du bist Jarvis.",
            uhr = { t + brain.aufrufe * 1000L },
        )
        s.converse()
        // Start vor dem ersten Versuch (aufrufe = 0), Text im zweiten (aufrufe = 2).
        assertEquals(2000L, s.messung.value!!.bisTextMs)
    }
}
