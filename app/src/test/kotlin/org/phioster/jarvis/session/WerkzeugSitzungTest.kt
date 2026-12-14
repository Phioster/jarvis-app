package org.phioster.jarvis.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.phioster.jarvis.brain.BrainStueck
import org.phioster.jarvis.brain.Role
import org.phioster.jarvis.fakes.FailingBrain
import org.phioster.jarvis.fakes.FakeBrain
import org.phioster.jarvis.fakes.FakeSpeechInput
import org.phioster.jarvis.fakes.FakeTools
import org.phioster.jarvis.fakes.FakeVoice
import org.phioster.jarvis.fakes.StueckBrain
import org.phioster.jarvis.stt.Recognition
import org.phioster.jarvis.tools.ToolCall
import org.phioster.jarvis.tools.ToolSpec
import org.phioster.jarvis.tools.mitAnzeige
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Der Werkzeugweg der Sitzung und der Verlauf ueber mehrere Fragen hinweg. */
@OptIn(ExperimentalCoroutinesApi::class)
class WerkzeugSitzungTest {

    private fun fragen(vararg saetze: String) =
        FakeSpeechInput(saetze.map { listOf<Recognition>(Recognition.Final(it)) }.toMutableList())

    private val toleranz = "Bohrung 25 H7: plus 21 und 0 Mikrometer. Kleinstmaß 25,000, Größtmaß 25,021 Millimeter."

    @Test
    fun muster_treffer_fragt_das_modell_nicht() = runTest {
        val brain = StueckBrain()
        val voice = FakeVoice()
        val tools = FakeTools(antworten = mapOf("25 H7" to toleranz))
        val s = AssistantSession(fragen("25 H7"), brain, voice, "Du bist Jarvis.", tools = tools, getippt = true)
        s.converse()
        assertEquals(0, brain.aufrufe)
        assertEquals(toleranz, voice.spoken.joinToString(" "))
        assertEquals(toleranz, s.ergebnis.value)
        assertEquals(listOf(true), tools.getipptGesehen)
        assertEquals(listOf("25 H7", toleranz), s.history.map { it.content })
    }

    @Test
    fun gesprochen_wird_nicht_als_getippt_gemeldet() = runTest {
        val tools = FakeTools()
        val s = AssistantSession(fragen("Hallo"), FakeBrain(listOf("Guten Tag.")), FakeVoice(), "x", tools = tools)
        s.converse()
        assertEquals(listOf(false), tools.getipptGesehen)
    }

    @Test
    fun aufruf_des_modells_laeuft_und_wird_gesprochen() = runTest {
        val call = ToolCall("gewinde", mapOf("bezeichnung" to "M8"))
        val brain = StueckBrain(listOf(BrainStueck.Aufruf(call)))
        val voice = FakeVoice()
        val spec = ToolSpec("gewinde", "Gewindedaten", "{}", 1_000L)
        val tools = FakeTools(aufrufAntworten = mapOf("gewinde" to "M8: Steigung 1,25 Millimeter."), liste = listOf(spec))
        val s = AssistantSession(fragen("Welches Kernloch hat M8?"), brain, voice, "x", tools = tools)
        s.converse()
        assertEquals(listOf(call), tools.gelaufen)
        assertEquals(listOf("M8: Steigung 1,25 Millimeter."), voice.spoken)
        assertEquals("M8: Steigung 1,25 Millimeter.", s.ergebnis.value)
        // Der Satz des Werkzeugs ist die Antwort: kein zweiter Modellaufruf.
        assertEquals(1, brain.aufrufe)
        assertEquals(listOf(spec), brain.letzteWerkzeuge)
        assertEquals("M8: Steigung 1,25 Millimeter.", s.history.last().content)
    }

    @Test
    fun text_vor_dem_aufruf_wird_gesprochen_text_danach_nicht() = runTest {
        val brain = StueckBrain(
            listOf(
                BrainStueck.Text("Ich rechne das aus. "),
                BrainStueck.Aufruf(ToolCall("rechnen", mapOf("ausdruck" to "12,5*3,2"))),
                BrainStueck.Text("Das sind ungefähr 41. "),
            ),
        )
        val voice = FakeVoice()
        val tools = FakeTools(aufrufAntworten = mapOf("rechnen" to "12,5 mal 3,2 gleich 40."))
        val s = AssistantSession(fragen("Was ist 12,5 mal 3,2"), brain, voice, "x", tools = tools)
        s.converse()
        assertEquals(listOf("Ich rechne das aus.", "12,5 mal 3,2 gleich 40."), voice.spoken)
        assertEquals("Ich rechne das aus. 12,5 mal 3,2 gleich 40.", s.history.last().content)
    }

    @Test
    fun werkzeugsatz_wird_nur_an_satzenden_geteilt() = runTest {
        // Kein Schnitt am Dezimalkomma, auch wenn der erste Satz lang ist.
        val lang = "Vorschub 0,1 bei Radius 0,4 ergibt rechnerisch eine Rautiefe Rz von 3,125 Mikrometer. Ra etwa 0,8."
        val voice = FakeVoice()
        val tools = FakeTools(antworten = mapOf("frage" to lang))
        AssistantSession(fragen("frage"), StueckBrain(), voice, "x", tools = tools).converse()
        assertEquals(listOf("Vorschub 0,1 bei Radius 0,4 ergibt rechnerisch eine Rautiefe Rz von 3,125 Mikrometer.", "Ra etwa 0,8."), voice.spoken)
    }

    @Test
    fun ein_aufruf_zaehlt_nicht_als_leere_antwort() = runTest {
        val brain = StueckBrain(listOf(BrainStueck.Aufruf(ToolCall("timer", mapOf("sekunden" to "300")))))
        val tools = FakeTools(aufrufAntworten = mapOf("timer" to "Timer über 5 Minuten läuft."))
        val s = AssistantSession(fragen("Timer"), brain, FakeVoice(), "x", tools = tools)
        s.converse()
        assertEquals(1, brain.aufrufe)
        assertEquals(SessionState.Idle, s.state.value)
    }

    @Test
    fun zweite_sitzung_schickt_die_erste_frage_mit() = runTest {
        var jetzt = 0L
        val verlauf = Verlauf(uhr = { jetzt })
        val tools = FakeTools(antworten = mapOf("Was ist 12,5 mal 3,2" to "12,5 mal 3,2 gleich 40."))
        AssistantSession(fragen("Was ist 12,5 mal 3,2"), StueckBrain(), FakeVoice(), "System", tools = tools, verlauf = verlauf).converse()

        jetzt = 60_000
        val brain = StueckBrain(listOf(BrainStueck.Text("Achtzig.")))
        AssistantSession(fragen("und mal 2"), brain, FakeVoice(), "System", tools = tools, verlauf = verlauf, getippt = true).converse()
        assertEquals(
            listOf(Role.SYSTEM to "System", Role.USER to "Was ist 12,5 mal 3,2", Role.ASSISTANT to "12,5 mal 3,2 gleich 40.", Role.USER to "und mal 2"),
            brain.letzterVerlauf.map { it.role to it.content },
        )
    }

    @Test
    fun nach_fuenf_minuten_geht_die_alte_frage_nicht_mehr_mit() = runTest {
        var jetzt = 0L
        val verlauf = Verlauf(uhr = { jetzt })
        AssistantSession(fragen("alt"), StueckBrain(listOf(BrainStueck.Text("Antwort."))), FakeVoice(), "System", verlauf = verlauf).converse()
        jetzt = 300_001
        val brain = StueckBrain(listOf(BrainStueck.Text("Neu.")))
        AssistantSession(fragen("neu"), brain, FakeVoice(), "System", verlauf = verlauf).converse()
        assertEquals(listOf("System", "neu"), brain.letzterVerlauf.map { it.content })
    }

    @Test
    fun eine_gescheiterte_frage_bleibt_nicht_im_verlauf() = runTest {
        val verlauf = Verlauf(uhr = { 0L })
        AssistantSession(fragen("geht schief"), FailingBrain(IllegalStateException("Ich bin gerade offline.")), FakeVoice(), "x", verlauf = verlauf).converse()
        assertTrue(verlauf.nachrichten().isEmpty())
    }

    @Test
    fun neue_frage_loescht_das_alte_ergebnis() = runTest {
        val tools = FakeTools(antworten = mapOf("25 H7" to toleranz))
        val s = AssistantSession(fragen("25 H7", "Danke"), StueckBrain(listOf(BrainStueck.Text("Gern."))), FakeVoice(), "x", tools = tools)
        s.converse()
        assertNull(s.ergebnis.value)
    }

    private fun uhr(): () -> Long {
        var t = 0L
        return { t += 100; t }
    }

    @Test
    fun messung_beim_muster_nennt_das_werkzeug() = runTest {
        val tools = FakeTools(antworten = mapOf("25 H7" to toleranz))
        val s = AssistantSession(fragen("25 H7"), StueckBrain(), FakeVoice(), "x", anbieter = { "Groq" }, uhr = uhr(), tools = tools)
        s.converse()
        val m = s.messung.value!!
        assertEquals("Werkzeug", m.anbieter)
        assertTrue(m.bisTextMs > 0)
        assertTrue(m.bisTonMs != null)
    }

    @Test
    fun messung_beim_aufruf_zaehlt_bis_zum_aufruf() = runTest {
        val brain = StueckBrain(listOf(BrainStueck.Aufruf(ToolCall("timer", emptyMap()))))
        val tools = FakeTools(aufrufAntworten = mapOf("timer" to "Timer läuft."))
        val s = AssistantSession(fragen("Timer"), brain, FakeVoice(), "x", anbieter = { "Claude" }, uhr = uhr(), tools = tools)
        s.converse()
        val m = s.messung.value!!
        assertEquals("Claude", m.anbieter)
        assertTrue(m.bisTextMs > 0)
        assertTrue(m.bisTonMs != null)
    }

    @Test
    fun anzeige_und_gesprochenes_koennen_sich_unterscheiden() = runTest {
        val voice = FakeVoice()
        val antwort = mitAnzeige("250 minus 0,05 gleich 249,95.", "Das ergibt 249,95.")
        val tools = FakeTools(aufrufAntworten = mapOf("rechnen" to antwort))
        val brain = StueckBrain(listOf(BrainStueck.Aufruf(ToolCall("rechnen", mapOf("ausdruck" to "250-0,05")))))
        val s = AssistantSession(fragen("Was ist 250 minus 0,05"), brain, voice, "x", tools = tools)
        s.converse()
        assertEquals(listOf("Das ergibt 249,95."), voice.spoken)
        assertEquals("250 minus 0,05 gleich 249,95.", s.ergebnis.value)
        // Im Verlauf steht die ganze Rechnung, damit „und mal 2" Zusammenhang hat.
        assertEquals("250 minus 0,05 gleich 249,95.", s.history.last().content)
    }
}
