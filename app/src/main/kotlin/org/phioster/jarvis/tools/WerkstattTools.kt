package org.phioster.jarvis.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.phioster.jarvis.werkstatt.Rechnung
import org.phioster.jarvis.werkstatt.allgemeinSatz
import org.phioster.jarvis.werkstatt.drehzahlSatz
import org.phioster.jarvis.werkstatt.gewindeSatz
import org.phioster.jarvis.werkstatt.klassenFuer
import org.phioster.jarvis.werkstatt.mitteSatz
import org.phioster.jarvis.werkstatt.parseNumber
import org.phioster.jarvis.werkstatt.passungSatz
import org.phioster.jarvis.werkstatt.rauheitSatz
import org.phioster.jarvis.werkstatt.rechne
import org.phioster.jarvis.werkstatt.toleranzSatz
import org.phioster.jarvis.werkstatt.zahlText

/*
 * Die Werkstatt-Werkzeuge. Jedes liefert einen fertigen Satz mit exakten
 * Zahlen; der wird woertlich gesprochen. Das Sprachmodell waehlt nur aus und
 * fuellt die Argumente -- gerechnet wird hier.
 */

/** Ein Argument fehlt oder ist unbrauchbar; der Satz geht direkt an den Nutzer. */
private class Unbrauchbar(val satz: String) : Exception(satz)

private class Feld(val name: String, val beschreibung: String, val pflicht: Boolean = true)

private class Werkzeug(
    name: String,
    beschreibung: String,
    felder: List<Feld>,
    private val lauf: (Map<String, String>) -> String,
) : Tool {
    override val spec = ToolSpec(
        name = name,
        beschreibung = beschreibung,
        schema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                felder.forEach { f ->
                    putJsonObject(f.name) {
                        put("type", "string")
                        put("description", f.beschreibung)
                    }
                }
            }
            put("required", JsonArray(felder.filter { it.pflicht }.map { JsonPrimitive(it.name) }))
        }.toString(),
        fristMs = 1_000L,
    )

    override suspend fun run(args: Map<String, String>): ToolResult =
        try {
            ToolResult.Erfolg(lauf(args))
        } catch (e: Unbrauchbar) {
            ToolResult.Fehlschlag(e.satz)
        }
}

private fun Map<String, String>.text(name: String, wort: String): String =
    this[name]?.trim()?.takeIf { it.isNotEmpty() } ?: throw Unbrauchbar("Mir fehlt $wort.")

private fun zahlAus(roh: String): Double? =
    parseNumber(roh.trim().removeSuffix("Millimeter").removeSuffix("mm").trim())

private fun Map<String, String>.zahl(name: String, mitArtikel: String): Double {
    val roh = text(name, mitArtikel)
    val nomen = mitArtikel.substringAfter(' ')
    return zahlAus(roh) ?: throw Unbrauchbar("${artikelGross(mitArtikel)} $nomen $roh verstehe ich nicht.")
}

private fun Map<String, String>.zahlOderNull(name: String, mitArtikel: String): Double? =
    if (this[name].isNullOrBlank()) null else zahl(name, mitArtikel)

// Akkusativ fuer „… verstehe ich nicht": aus „der Durchmesser" wird „Den Durchmesser".
private fun artikelGross(mitArtikel: String) = when (val artikel = mitArtikel.substringBefore(' ')) {
    "der" -> "Den"
    else -> artikel.replaceFirstChar { it.uppercase() }
}

private val GESPROCHEN = listOf("*" to " mal ", "×" to " mal ", "/" to " durch ", "÷" to " durch ", ":" to " durch ", "+" to " plus ", "^" to " hoch ")

/** Der Ausdruck so, wie man ihn vorliest: „12.5*3.2" wird „12,5 mal 3,2". */
private fun vorlesbar(ausdruck: String): String {
    var t = ausdruck.replace('.', ',')
    GESPROCHEN.forEach { (zeichen, wort) -> t = t.replace(zeichen, wort) }
    // Ein Minus zwischen zwei Operanden ist ein „minus"; ein Vorzeichen bleibt stehen.
    t = t.replace(Regex("""(?<=[\d)\s])\s*[-−–]\s*(?=[\d(a-zA-Zπ])"""), " minus ")
    return t.replace(Regex("""\s+"""), " ").replace("( ", "(").replace(" )", ")").trim()
}

fun werkstattTools(): List<Tool> = listOf(
    Werkzeug(
        "rechnen",
        "Rechnet einen Ausdruck exakt aus. IMMER benutzen, wenn etwas gerechnet werden soll -- nie selbst rechnen.",
        listOf(Feld("ausdruck", "Der Ausdruck mit Ziffern, z. B. (25,021-25)*1000. Erlaubt: + - * / ^ Klammern, wurzel(), sin(), cos(), tan() in Grad, pi.")),
    ) { a ->
        val ausdruck = a.text("ausdruck", "der Ausdruck")
        when (val r = rechne(ausdruck)) {
            // Ein Satz voller Zahlen klingt hoelzern: gesprochen wird nur das
            // Ergebnis, die Rechnung steht zum Nachlesen auf dem Bildschirm.
            is Rechnung.Wert -> mitAnzeige(
                anzeige = "${vorlesbar(ausdruck)} gleich ${zahlText(r.zahl)}.",
                gesprochen = "Das ergibt ${zahlText(r.zahl)}.",
            )
            is Rechnung.Fehler -> r.satz
        }
    },
    Werkzeug(
        "toleranzmitte",
        "Mitte einer Toleranz: aus Nennmaß und zwei Abmaßen (z. B. 25,4 -0,02 -0,05) das Mittenmaß, das Plus/Minus und die Grenzmaße. " +
            "IMMER benutzen, wenn nach Mitte, Mittelwert oder Toleranzmitte eines Maßes gefragt wird.",
        listOf(
            Feld("nennmass", "Nennmaß in Millimetern, z. B. 25,4."),
            Feld("abmass_oben", "Erstes Abmaß in Millimetern mit Vorzeichen, z. B. -0,02 oder +0,1."),
            Feld("abmass_unten", "Zweites Abmaß in Millimetern mit Vorzeichen, z. B. -0,05 oder 0."),
        ),
    ) { a ->
        mitteSatz(
            a.text("nennmass", "das Nennmaß"),
            a.text("abmass_oben", "das obere Abmaß"),
            a.text("abmass_unten", "das untere Abmaß"),
        )
    },
    Werkzeug(
        "iso_toleranz",
        "Grenzabmaße und Grenzmaße einer ISO-Toleranzklasse (ISO 286), z. B. 25 H7. IMMER benutzen, nie Werte aus dem Gedächtnis nennen.",
        listOf(
            Feld("nennmass", "Nennmaß in Millimetern, z. B. 25 oder 25,5."),
            Feld("klasse", "Toleranzklasse wie H7, g6 oder js6."),
            Feld("teil", "Bohrung oder Welle -- nur angeben, wenn der Nutzer es ausdrücklich gesagt hat.", pflicht = false),
        ),
    ) { a ->
        val nennmass = a.zahl("nennmass", "das Nennmaß")
        val klasse = a.text("klasse", "die Klasse")
        val klassen = klassenFuer(klasse, a["teil"], getippt = a["getippt"] == "ja")
        if (klassen.isEmpty()) "$klasse kenne ich nicht." else klassen.joinToString(" ") { toleranzSatz(nennmass, it) }
    },
    Werkzeug(
        "passung",
        "Art und Spiel oder Übermaß einer ISO-Passung aus Bohrung und Welle, z. B. 25 H7/g6. IMMER benutzen, nie Werte selbst nennen.",
        listOf(
            Feld("nennmass", "Nennmaß in Millimetern."),
            Feld("bohrung", "Toleranzklasse der Bohrung, z. B. H7 (die zuerst genannte Klasse)."),
            Feld("welle", "Toleranzklasse der Welle, z. B. g6 (die zweite Klasse)."),
        ),
    ) { a ->
        val nennmass = a.zahl("nennmass", "das Nennmaß")
        passungSatz(nennmass, a.text("bohrung", "die Bohrung"), a.text("welle", "die Welle"))
    },
    Werkzeug(
        "allgemeintoleranz",
        "Allgemeintoleranz für ein Längenmaß nach ISO 2768-1. Benutzen, wenn nach Allgemeintoleranz oder Freimaßtoleranz gefragt wird.",
        listOf(
            Feld("nennmass", "Nennmaß in Millimetern."),
            Feld("klasse", "fein, mittel, grob oder sehr grob (auch f, m, c, v)."),
        ),
    ) { a -> allgemeinSatz(a.zahl("nennmass", "das Nennmaß"), a.text("klasse", "die Klasse")) },
    Werkzeug(
        "gewinde",
        "Steigung, Kernlochbohrer und Flankendurchmesser eines metrischen ISO-Gewindes. Benutzen bei Fragen wie 'Kernloch M8'.",
        listOf(Feld("bezeichnung", "Gewindebezeichnung, z. B. M8 (Regelgewinde) oder M8x1 (Feingewinde).")),
    ) { a -> gewindeSatz(a.text("bezeichnung", "die Gewindebezeichnung")) },
    Werkzeug(
        "drehzahl",
        "Rechnet Schnittgeschwindigkeit in Drehzahl um oder umgekehrt. Genau eines von beiden angeben.",
        listOf(
            Feld("durchmesser", "Durchmesser in Millimetern."),
            Feld("schnittgeschwindigkeit", "Schnittgeschwindigkeit vc in Meter pro Minute, wenn die Drehzahl gesucht ist.", pflicht = false),
            Feld("drehzahl", "Drehzahl in Umdrehungen pro Minute, wenn die Schnittgeschwindigkeit gesucht ist.", pflicht = false),
        ),
    ) { a ->
        val vc = a.zahlOderNull("schnittgeschwindigkeit", "die Schnittgeschwindigkeit")
        val n = a.zahlOderNull("drehzahl", "die Drehzahl")
        if (vc == null && n == null) drehzahlSatz(null, null, 1.0) else drehzahlSatz(vc, n, a.zahl("durchmesser", "der Durchmesser"))
    },
    Werkzeug(
        "rauheit",
        "Theoretische Rauheit Rz und Ra beim Drehen aus Vorschub und Eckenradius, oder der Vorschub für ein gewünschtes Rz.",
        listOf(
            Feld("radius", "Eckenradius der Schneide in Millimetern, z. B. 0,4."),
            Feld("vorschub", "Vorschub in Millimeter pro Umdrehung, wenn die Rauheit gesucht ist.", pflicht = false),
            Feld("rz", "Gewünschtes Rz in Mikrometern, wenn der Vorschub gesucht ist.", pflicht = false),
        ),
    ) { a ->
        val f = a.zahlOderNull("vorschub", "der Vorschub")
        val rz = a.zahlOderNull("rz", "das Rz")
        if (f == null && rz == null) rauheitSatz(null, null, 1.0) else rauheitSatz(f, rz, a.zahl("radius", "der Radius"))
    },
)
