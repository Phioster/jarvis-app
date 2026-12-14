package org.phioster.jarvis.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

/** Open-Meteo braucht keinen Schluessel -- deshalb steht hier nichts Geheimes. */

data class Wetter(
    val jetztGrad: Int,
    val code: Int,
    val maxGrad: Int,
    val minGrad: Int,
    val codeMorgen: Int,
    val maxMorgen: Int,
    val minMorgen: Int,
)

fun wetterUrl(breite: Double, laenge: Double): String =
    "https://api.open-meteo.com/v1/forecast" +
        "?latitude=$breite&longitude=$laenge" +
        "&current=temperature_2m,weather_code" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
        "&forecast_days=2&timezone=auto"

fun geocodeUrl(ort: String): String =
    "https://geocoding-api.open-meteo.com/v1/search" +
        "?name=${ort.trim().replace(" ", "+")}&count=1&language=de&format=json"

private val JSON = Json { ignoreUnknownKeys = true }

fun zerlegeWetter(json: String): Wetter {
    val wurzel = JSON.parseToJsonElement(json).jsonObject
    val jetzt = wurzel.getValue("current").jsonObject
    val taeglich = wurzel.getValue("daily").jsonObject
    fun tag(feld: String, i: Int) =
        taeglich.getValue(feld).jsonArray[i].jsonPrimitive.content.toDouble()
    return Wetter(
        jetztGrad = jetzt.getValue("temperature_2m").jsonPrimitive.content.toDouble().roundToInt(),
        code = jetzt.getValue("weather_code").jsonPrimitive.content.toDouble().roundToInt(),
        maxGrad = tag("temperature_2m_max", 0).roundToInt(),
        minGrad = tag("temperature_2m_min", 0).roundToInt(),
        codeMorgen = tag("weather_code", 1).roundToInt(),
        maxMorgen = tag("temperature_2m_max", 1).roundToInt(),
        minMorgen = tag("temperature_2m_min", 1).roundToInt(),
    )
}

/** null, wenn der Ort nicht gefunden wurde -- dann sagt das Werkzeug das auch. */
fun zerlegeGeocode(json: String): Pair<Double, Double>? {
    val wurzel = JSON.parseToJsonElement(json).jsonObject
    val erster = (wurzel["results"] ?: return null).jsonArray.firstOrNull() ?: return null
    val o = erster.jsonObject
    return o.getValue("latitude").jsonPrimitive.content.toDouble() to
        o.getValue("longitude").jsonPrimitive.content.toDouble()
}
