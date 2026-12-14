package org.phioster.jarvis.tools

import okhttp3.OkHttpClient

/**
 * Open-Meteo, ohne Schluessel und ohne Konto.
 *
 * [ortName] und [koordinaten] werden hereingereicht statt Settings direkt zu
 * lesen: so bleibt dieses Werkzeug frei von Android und der Wohnort kann sich
 * aendern, ohne dass hier etwas neu gebaut wird.
 */
class WeatherTool(
    private val client: OkHttpClient,
    private val ortName: () -> String,
    private val koordinaten: () -> Pair<Double, Double>?,
    private val phrasing: Phrasing = Phrasing(),
) : Tool {

    override val spec = ToolSpec(
        name = "wetter",
        beschreibung = "Wetter für heute oder morgen, am Wohnort oder an einem genannten Ort. IMMER benutzen, nie Wetter erfinden.",
        schema = """
            {"type":"object",
             "properties":{
               "ort":{"type":"string","description":"Ortsname; fehlt er, gilt der Wohnort"},
               "tag":{"type":"string","enum":["heute","morgen"],"description":"heute oder morgen"}},
             "required":["tag"]}
        """.trimIndent(),
        fristMs = 4_000L,
    )

    override suspend fun run(args: Map<String, String>): ToolResult {
        val gefragterOrt = args["ort"]?.trim().orEmpty()
        val (breite, laenge) = if (gefragterOrt.isNotBlank()) {
            zerlegeGeocode(holeText(client, geocodeUrl(gefragterOrt)))
                ?: return ToolResult.Fehlschlag("Den Ort $gefragterOrt finde ich nicht.")
        } else {
            koordinaten() ?: return ToolResult.Fehlschlag(
                "Ich weiß nicht, wo du bist. Trag deinen Wohnort in den Einstellungen ein.",
            )
        }
        val anzeige = if (gefragterOrt.isNotBlank()) {
            gefragterOrt.replaceFirstChar { it.uppercase() }
        } else {
            ortName()
        }
        val wetter = zerlegeWetter(holeText(client, wetterUrl(breite, laenge)))
        return ToolResult.Erfolg(wetterSatz(anzeige, args["tag"] ?: "heute", wetter, phrasing))
    }
}
