package org.phioster.jarvis.tools

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ToolBoxTest {

    /** Antwortet nach [dauerMs] (virtuelle Zeit) oder wirft, wenn [fehler] gesetzt ist. */
    private class TestWerkzeug(
        name: String,
        private val antwort: String = "fertig",
        private val dauerMs: Long = 0L,
        private val fehler: Throwable? = null,
        fristMs: Long = 4_000L,
    ) : Tool {
        override val spec = ToolSpec(name, "Testwerkzeug", "{}", fristMs)
        override suspend fun run(args: Map<String, String>): ToolResult {
            delay(dauerMs)
            fehler?.let { throw it }
            return ToolResult.Erfolg(antwort)
        }
    }

    private fun box(vararg werkzeuge: Tool) =
        ToolBox(IntentRouter(), ToolRegistry(werkzeuge.toList()), Phrasing(Random(1)))

    @Test
    fun ohne_muster_bleibt_es_beim_modell() = runTest {
        assertNull(box(TestWerkzeug("timer")).handle("Erzähl mir einen Witz", getippt = false))
    }

    @Test
    fun muster_ohne_passendes_werkzeug_geht_ans_modell() = runTest {
        // Der Router trifft „timer", die Registry kennt es nicht: kein Fehler,
        // sondern der normale Weg.
        assertNull(box(TestWerkzeug("kurs")).handle("Timer zehn Minuten", getippt = false))
    }

    @Test
    fun treffer_liefert_den_satz_des_werkzeugs() = runTest {
        val b = box(TestWerkzeug("timer", antwort = "Timer läuft."))
        assertEquals("Timer läuft.", b.handle("Timer zehn Minuten", getippt = false))
    }

    @Test
    fun die_frist_wird_eingehalten() = runTest {
        val b = box(TestWerkzeug("timer", dauerMs = 9_000L, fristMs = 1_000L))
        val satz = b.handle("Timer zehn Minuten", getippt = false)
        // Mit dem festen Phrasing(Random(1)) ist der genaue Satz vorhersagbar --
        // ermittelt, indem der Test einmal mit einem println lief. Gleichheit statt
        // nur "nicht leer" haelt fest, dass wirklich der NICHT_ERREICHBAR-Zweig
        // gelaufen ist, nicht irgendein anderer Satz.
        assertEquals("Der Dienst antwortet gerade nicht.", satz)
    }

    @Test
    fun ein_werfendes_werkzeug_beendet_nichts() = runTest {
        val b = box(TestWerkzeug("timer", fehler = IllegalStateException("Netz weg")))
        val satz = b.handle("Timer zehn Minuten", getippt = false)
        assertTrue(satz != null && satz.isNotBlank())
    }

    /**
     * Haelt die Reihenfolge der catch-Zweige in ToolBox fest: TimeoutCancellationException
     * MUSS vor CancellationException stehen, weil Ersteres von Letzterem erbt. Hier geht es
     * um eine Frist von AUSSEN um handle() herum (nicht die werkzeugeigene fristMs) --
     * genau die faengt der zweite Zweig (catch (e: CancellationException) { throw e })
     * unveraendert wieder ein und reicht sie weiter, statt sie in einen gesprochenen Satz
     * zu verwandeln. Nur so bleibt die Sitzung von aussen abbrechbar.
     *
     * Gegenprobe (gedanklich, nicht im Code): vertauscht man die beiden catch-Zweige in
     * ToolBox, faengt der jetzt ERSTE, generische catch (e: CancellationException) auch
     * diese aeussere TimeoutCancellationException und wirft sie zwar ebenfalls weiter
     * (throw e) -- ABER der eigentliche Fehler liegt dann beim werkzeugeigenen Timeout:
     * eine langsame fristMs-Ueberschreitung wuerde dann NICHT mehr als Satz beantwortet,
     * sondern als CancellationException aus handle() geworfen und risse die ganze Sitzung
     * mit. Das deckt der Test oben (die_frist_wird_eingehalten) auf: bei vertauschten
     * Zweigen schlaegt DORT die assertEquals fehl, weil b.handle(...) dann eine
     * TimeoutCancellationException wirft statt einen Satz zurueckzugeben -- der Test hier
     * bleibt in beiden Reihenfolgen gruen, weil die aeussere Frist so oder so eine
     * CancellationException ist, die weitergereicht wird. Beide Tests zusammen legen die
     * Reihenfolge fest.
     */
    @Test
    fun eine_aeussere_frist_bleibt_wirksam() = runTest {
        val b = box(TestWerkzeug("timer", dauerMs = 10_000L, fristMs = 20_000L))
        assertFailsWith<TimeoutCancellationException> {
            withTimeout(500L) { b.handle("Timer zehn Minuten", getippt = false) }
        }
    }

    @Test
    fun aufruf_des_modells_laeuft_ueber_dieselbe_frist() = runTest {
        val b = box(TestWerkzeug("rechnen", antwort = "Vierzig."))
        assertEquals("Vierzig.", b.run(ToolCall("rechnen", mapOf("ausdruck" to "12,5*3,2"))))
    }

    @Test
    fun unbekanntes_werkzeug_wird_ein_satz() = runTest {
        assertEquals("Dieses Werkzeug habe ich nicht.", box().run(ToolCall("gibtsnicht", emptyMap())))
    }

    @Test
    fun aufruf_ueber_der_frist_wird_ein_satz() = runTest {
        val b = box(TestWerkzeug("rechnen", dauerMs = 5_000L, fristMs = 1_000L))
        assertTrue(b.run(ToolCall("rechnen", emptyMap())).isNotBlank())
    }

    @Test
    fun specs_nennt_alle_werkzeuge() {
        assertEquals(listOf("a", "b"), box(TestWerkzeug("a"), TestWerkzeug("b")).specs().map { it.name })
    }
}
