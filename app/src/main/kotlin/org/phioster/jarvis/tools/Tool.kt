package org.phioster.jarvis.tools

/**
 * Der Vertrag eines Werkzeugs.
 *
 * [schema] ist ein JSON-Schema-Objekt im OpenAI-Format: das Sprachmodell
 * bekommt es mit jeder Anfrage und waehlt danach das Werkzeug.
 *
 * [fristMs] gehoert ans Werkzeug, nicht an den Aufrufer -- ein Geraeteaufruf
 * darf eine Sekunde brauchen, ein Netzaufruf vier.
 */
data class ToolSpec(
    val name: String,
    val beschreibung: String,
    val schema: String,
    val fristMs: Long,
)

sealed interface ToolResult {
    val satz: String
    data class Erfolg(override val satz: String) : ToolResult
    data class Fehlschlag(override val satz: String) : ToolResult
}

interface Tool {
    val spec: ToolSpec
    suspend fun run(args: Map<String, String>): ToolResult
}

/** Werkzeugname plus Argumente -- vom Router oder vom Sprachmodell. */
data class ToolCall(val name: String, val args: Map<String, String>)

/**
 * Der einzige Beruehrungspunkt der Zustandsmaschine mit den Werkzeugen.
 */
interface Tools {
    /**
     * Muster-Weg, ohne Netz. null heisst: kein Muster trifft, weiter ans Modell.
     * [getippt] entscheidet bei Toleranzklassen, ob die Schreibweise zaehlt.
     */
    suspend fun handle(utterance: String, getippt: Boolean): String?

    /** Ein Aufruf, den das Modell gewaehlt hat. Liefert immer einen sprechbaren Satz. */
    suspend fun run(call: ToolCall): String

    /** Was dem Modell angeboten wird. */
    fun specs(): List<ToolSpec>

    /** Solange keine Werkzeuge verdrahtet sind. */
    object Keine : Tools {
        override suspend fun handle(utterance: String, getippt: Boolean): String? = null
        override suspend fun run(call: ToolCall): String = UNBEKANNTES_WERKZEUG
        override fun specs(): List<ToolSpec> = emptyList()
    }
}

const val UNBEKANNTES_WERKZEUG = "Dieses Werkzeug habe ich nicht."

/*
 * Ein Werkzeug darf etwas anderes zeigen, als es spricht: bei einer Rechnung
 * steht die ganze Rechnung da, gesprochen wird nur das Ergebnis. Beides reist
 * in EINEM Text, getrennt durch ein unsichtbares Zeichen -- ohne das Zeichen
 * ist Anzeige gleich Gesprochenem.
 */
private const val TRENNER = '\u001F'

fun mitAnzeige(anzeige: String, gesprochen: String): String = anzeige + TRENNER + gesprochen

fun anzeigeVon(satz: String): String = satz.substringBefore(TRENNER)

fun gesprochenVon(satz: String): String = satz.substringAfter(TRENNER)
