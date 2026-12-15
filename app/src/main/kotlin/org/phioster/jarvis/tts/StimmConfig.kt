package org.phioster.jarvis.tts

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Sprech-Einstellungen einer Piper-Stimme (Abschnitt `inference` der Begleitdatei). */
data class Skalen(val noiseScale: Float, val lengthScale: Float, val noiseW: Float)

/** Die ruhigen Werte, mit denen die eigene Stimme abgenommen wurde. */
val RUHIGE_SKALEN = Skalen(noiseScale = 0.5f, lengthScale = 1.0f, noiseW = 0.333f)

private fun objekt(configJson: String): JsonObject? =
    runCatching { Json.parseToJsonElement(configJson) as? JsonObject }.getOrNull()

/**
 * Liest die Sprech-Einstellungen aus der Begleitdatei. Jedes fehlende oder
 * unsinnige Feld (nicht positiv, keine Zahl) faellt einzeln auf [RUHIGE_SKALEN] zurueck.
 */
fun leseSkalen(configJson: String): Skalen {
    val inf = objekt(configJson)?.get("inference") as? JsonObject
    fun wert(name: String, sonst: Float): Float {
        val v = runCatching { inf?.get(name)?.jsonPrimitive?.floatOrNull }.getOrNull()
        return if (v != null && v > 0f && v.isFinite()) v else sonst
    }
    return Skalen(
        noiseScale = wert("noise_scale", RUHIGE_SKALEN.noiseScale),
        lengthScale = wert("length_scale", RUHIGE_SKALEN.lengthScale),
        noiseW = wert("noise_w", RUHIGE_SKALEN.noiseW),
    )
}

/** Wahr, wenn die Datei wie eine Piper-Begleitdatei aussieht: Lauttabelle und Abtastrate sind da. */
fun istPiperConfig(configJson: String): Boolean {
    val o = objekt(configJson) ?: return false
    val tabelle = o["phoneme_id_map"] as? JsonObject ?: return false
    val rate = runCatching { (o["audio"] as? JsonObject)?.get("sample_rate")?.jsonPrimitive?.intOrNull }.getOrNull()
    return tabelle.isNotEmpty() && rate != null && rate > 0
}

/**
 * Die Eintraege, die sherpa-onnx in den ONNX-Metadaten erwartet, abgeleitet
 * aus der Begleitdatei. Fehlt `sample_rate`, `n_speakers`, `language` oder
 * `comment`, beendet sherpa-onnx den Prozess nativ -- ohne Java-Ausnahme.
 * Deshalb steht `language` IMMER da: aus der Begleitdatei, sonst die
 * espeak-Stimme (bei selbst exportierten Stimmen fehlt der Abschnitt).
 */
fun onnxMetadatenAus(configJson: String): List<Pair<String, String>> {
    val cfg = objekt(configJson) ?: error("Begleitdatei ist kein JSON")
    fun text(o: JsonObject?, name: String) = runCatching { o?.get(name)?.jsonPrimitive?.content }.getOrNull()
    val sampleRate = text(cfg["audio"] as? JsonObject, "sample_rate") ?: error("audio.sample_rate fehlt in model.onnx.json")
    val nSpeakers = text(cfg, "num_speakers") ?: error("num_speakers fehlt in model.onnx.json")
    val voice = text(cfg["espeak"] as? JsonObject, "voice") ?: error("espeak.voice fehlt in model.onnx.json")
    val phonemeType = text(cfg, "phoneme_type") ?: error("phoneme_type fehlt in model.onnx.json")
    val sprache = (cfg["language"] as? JsonObject)?.let { text(it, "name_english") ?: text(it, "code") }
        ?.takeIf { it.isNotBlank() } ?: voice
    return listOf(
        "model_type" to "vits",
        "comment" to "piper",
        "language" to sprache,
        "voice" to voice,
        "has_espeak" to if (phonemeType == "espeak") "1" else "0",
        "n_speakers" to nSpeakers,
        "sample_rate" to sampleRate,
    )
}

/**
 * Der Inhalt von `tokens.txt` fuer sherpa-onnx, erzeugt aus der
 * `phoneme_id_map` der Begleitdatei: eine Zeile je ID, aufsteigend sortiert,
 * "<Symbol> <ID>".
 *
 * Nur Einzelzeichen: sherpa-onnx beendet den Prozess nativ bei jedem Symbol
 * aus mehreren Zeichen. Piper 1.8.0 traegt fuenf Doppellaute ein ("aɪ" ...),
 * die weder Training noch Synthese je benutzen, weil beide zeichenweise zerlegen.
 */
fun tokensAus(configJson: String): String {
    val map = objekt(configJson)?.get("phoneme_id_map") as? JsonObject
        ?: error("phoneme_id_map fehlt in model.onnx.json")
    return map.entries
        .filter { (symbol, _) -> symbol.codePointCount(0, symbol.length) == 1 }
        .flatMap { (symbol, ids) -> (ids as JsonArray).map { (it.jsonPrimitive.intOrNull ?: error("ID zu $symbol ist keine Zahl")) to symbol } }
        .sortedBy { it.first }
        .joinToString("") { (id, symbol) -> "$symbol $id\n" }
}

/*
 * Sprechweise, nach Gehoer gewaehlt (15.12.2026): sieben Prozent mehr Laenge
 * als die Stimme vorgibt und eine Viertelsekunde Stille nach jedem Satz.
 * Ohne die Stille haengen die Saetze direkt aneinander und wirken gehetzt.
 */
private const val TEMPO = 1.07f
private const val SATZPAUSE_MS = 250

fun sprechLaenge(skalen: Skalen): Float = skalen.lengthScale * TEMPO

fun mitSatzpause(pcm: ShortArray, abtastrate: Int): ShortArray =
    pcm.copyOf(pcm.size + abtastrate * SATZPAUSE_MS / 1000)
