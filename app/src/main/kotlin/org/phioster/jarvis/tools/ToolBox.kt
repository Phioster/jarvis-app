package org.phioster.jarvis.tools

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException

/**
 * Verbindet Router und Registry und haelt die Frist ein.
 *
 * Ein Sprachassistent darf nicht haengen: jedes Werkzeug laeuft unter der Frist
 * aus seinem [ToolSpec] -- 4 s fuers Netz, 1 s fuers Geraet -- und es gibt
 * bewusst KEINEN zweiten Versuch. Ein langsames Werkzeug wuerde die Wartezeit
 * sonst nur verdoppeln.
 */
class ToolBox(
    private val router: IntentRouter,
    private val registry: ToolRegistry,
    private val phrasing: Phrasing = Phrasing(),
) : Tools {

    override suspend fun handle(utterance: String, getippt: Boolean): String? {
        val call = router.route(utterance, getippt) ?: return null
        // Muster getroffen, Werkzeug nicht vorhanden: die Frage geht ans Modell,
        // statt in einem Fehler zu enden.
        val tool = registry.find(call.name) ?: return null
        return ausfuehren(tool, call)
    }

    override suspend fun run(call: ToolCall): String {
        val tool = registry.find(call.name) ?: return UNBEKANNTES_WERKZEUG
        return ausfuehren(tool, call)
    }

    override fun specs(): List<ToolSpec> = registry.specs()

    private suspend fun ausfuehren(tool: Tool, call: ToolCall): String =
        try {
            withTimeout(tool.spec.fristMs) { tool.run(call.args) }.satz
        } catch (e: TimeoutCancellationException) {
            // MUSS vor CancellationException stehen -- TimeoutCancellationException
            // IST eine. Andersherum verschluckt dieser Zweig den Abbruch der
            // Sitzung selbst.
            phrasing.variante(NICHT_ERREICHBAR)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            phrasing.variante(NICHT_ERREICHBAR)
        }

    private companion object {
        val NICHT_ERREICHBAR = listOf(
            "Der Dienst antwortet gerade nicht.",
            "Ich komme im Moment nicht an die Daten.",
            "Das hat zu lange gedauert, ich habe abgebrochen.",
        )
    }
}
