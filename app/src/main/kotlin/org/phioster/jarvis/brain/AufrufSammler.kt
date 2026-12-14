package org.phioster.jarvis.brain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.phioster.jarvis.tools.ToolCall
import org.phioster.jarvis.tools.ToolSpec

/**
 * Setzt einen Werkzeugaufruf zusammen, der im Antwortstrom in Stuecken kommt:
 * erst der Name, dann das Argument-JSON in beliebig vielen Teilen. Beide
 * Anbieterformate (OpenAI-Stil und Claude) fuettern denselben Sammler.
 *
 * Es zaehlt nur EIN Aufruf -- der mit dem kleinsten Index. Schickt ein Modell
 * mehrere, laufen die uebrigen nicht.
 */
class AufrufSammler {
    private class Teil(var name: String = "", val argumente: StringBuilder = StringBuilder())

    private val teile = sortedMapOf<Int, Teil>()

    /** Ein fehlender Index zaehlt als 0. Der Name wird gesetzt, nie angehaengt. */
    fun name(index: Int?, name: String) {
        if (name.isEmpty()) return
        val teil = teile.getOrPut(index ?: 0) { Teil() }
        if (!vollstaendig(teil)) teil.name = name
    }

    fun argumente(index: Int?, stueck: String) {
        val teil = teile.getOrPut(index ?: 0) { Teil() }
        if (!vollstaendig(teil)) teil.argumente.append(stueck)
    }

    // Manche Dienste schicken zwei Aufrufe ohne Index (oder beide mit 0). Ist
    // der erste schon vollstaendig, darf der zweite ihn nicht ueberschreiben --
    // sonst entstuende aus beiden ein unlesbarer und keiner liefe.
    private fun vollstaendig(teil: Teil): Boolean =
        teil.name.isNotEmpty() && teil.argumente.isNotBlank() &&
            runCatching { Json.parseToJsonElement(teil.argumente.toString()) }.getOrNull() is JsonObject

    /** null, wenn kein Aufruf kam, der Name fehlt oder das JSON unlesbar ist. */
    fun ersterAufruf(): ToolCall? {
        val teil = teile.values.firstOrNull() ?: return null
        if (teil.name.isEmpty()) return null
        val roh = teil.argumente.toString().trim()
        if (roh.isEmpty()) return ToolCall(teil.name, emptyMap())
        val objekt = runCatching { Json.parseToJsonElement(roh) }.getOrNull() as? JsonObject ?: return null
        val args = buildMap {
            objekt.forEach { (schluessel, wert) -> alsText(wert)?.let { put(schluessel, it) } }
        }
        return ToolCall(teil.name, args)
    }

    // Werkzeuge bekommen nur Text. Zahl und Wahrheitswert werden zu ihrem Text,
    // null faellt weg (das Argument gilt dann als nicht angegeben).
    private fun alsText(wert: JsonElement): String? = when (wert) {
        is JsonNull -> null
        is JsonPrimitive -> wert.content
        else -> wert.toString()
    }
}

/** Die Werkzeugliste im OpenAI-Format (`tools` der Chat-Completions-Anfrage). */
fun werkzeugeAlsJson(werkzeuge: List<ToolSpec>): JsonArray = JsonArray(
    werkzeuge.map { w ->
        // Ein Schema, das kein Objekt ist, wuerde die ganze Anfrage kippen.
        val schema = (runCatching { Json.parseToJsonElement(w.schema) }.getOrNull() as? JsonObject)
            ?.takeIf { "type" in it }
            ?: JsonObject(mapOf("type" to JsonPrimitive("object"), "properties" to JsonObject(emptyMap())))
        JsonObject(
            mapOf(
                "type" to JsonPrimitive("function"),
                "function" to JsonObject(
                    mapOf(
                        "name" to JsonPrimitive(w.name),
                        "description" to JsonPrimitive(w.beschreibung),
                        "parameters" to schema,
                    ),
                ),
            ),
        )
    },
)

/**
 * Merkt sich je Modell, ob es Werkzeuge ueberhaupt annimmt. Ein einzelnes
 * HTTP 400 heisst das noch nicht -- so antwortet ein Dienst auch, wenn das
 * Modell einmal einen ungueltigen Aufruf erzeugt hat. Erst zwei Ablehnungen
 * in Folge schalten die Werkzeuge fuer dieses Modell ab (bis zum App-Neustart).
 */
class WerkzeugMerker {
    private val ablehnungen = HashMap<String, Int>()

    @Synchronized fun darf(modell: String): Boolean = (ablehnungen[modell] ?: 0) < 2

    @Synchronized fun abgelehnt(modell: String) {
        ablehnungen[modell] = (ablehnungen[modell] ?: 0) + 1
    }

    @Synchronized fun angenommen(modell: String) {
        ablehnungen.remove(modell)
    }
}
