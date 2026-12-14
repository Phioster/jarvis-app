package org.phioster.jarvis.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.phioster.jarvis.tools.ToolSpec
import android.util.Log
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Fehler, die der Nutzer gesprochen zu hoeren bekommt. */
sealed class BrainError(message: String) : IOException(message) {
    class NoKey : BrainError("Es ist kein Schluessel hinterlegt.")
    class Offline : BrainError("Ich bin gerade offline.")
    class QuotaReached : BrainError("Das Kontingent ist aufgebraucht.")
    class Upstream(val code: Int) : BrainError("Der Dienst antwortet nicht, Fehler $code.")
}

class OpenAiCompatBrain(
    private val config: BrainConfig,
    private val client: OkHttpClient = defaultClient(),
) : Brain {

    override fun reply(history: List<ChatMessage>): Flow<String> =
        SseParser.contentChunks(zeilen(history, emptyList())).flowOn(Dispatchers.IO)

    override fun antworte(history: List<ChatMessage>, werkzeuge: List<ToolSpec>): Flow<BrainStueck> =
        SseParser.stuecke(zeilen(history, werkzeuge)).flowOn(Dispatchers.IO)

    private fun zeilen(history: List<ChatMessage>, werkzeuge: List<ToolSpec>): Flow<String> = flow {
            if (config.apiKey.isBlank()) throw BrainError.NoKey()

            var mitWerkzeugen = werkzeuge.isNotEmpty() && merker.darf(config.model)
            var response: Response
            while (true) {
                val body = buildBody(history, if (mitWerkzeugen) werkzeuge else emptyList()).toString()
                    .toRequestBody("application/json".toMediaType())

                val request = Request.Builder()
                    .url("${config.baseUrl.trimEnd('/')}/chat/completions")
                    .addHeader("Authorization", "Bearer ${config.apiKey}")
                    .post(body)
                    .build()

                // Absende-Zeile: bleibt sie ohne die Abschluss-Zeile unten stehen, hing
                // die Anfrage -- genau der Fall, den ein Protokoll am Gespraechsende
                // nie zu sehen bekommt, weil das Gespraech dann nie endet.
                Log.i(DIAG, "Anfrage an ${config.provider.name}, Modell ${config.model}, Werkzeuge=${mitWerkzeugen}")
                response = try {
                    client.newCall(request).execute()
                } catch (e: IOException) {
                    Log.w(DIAG, "Verbindung zu ${config.baseUrl} gescheitert: ${e.javaClass.simpleName}: ${e.message}")
                    throw BrainError.Offline()
                }
                // HTTP 400 MIT Werkzeugliste: entweder kann das Modell keine
                // Werkzeuge, oder es hat einen ungueltigen Aufruf erzeugt. In
                // beiden Faellen bekommt der Nutzer eine Antwort -- einmal ohne
                // Werkzeuge wiederholen.
                if (response.code == 400 && mitWerkzeugen) {
                    val grund = runCatching { response.peekBody(400).string() }.getOrDefault("")
                    Log.w(DIAG, "HTTP 400 mit Werkzeugen (Modell ${config.model}), wiederhole ohne: ${grund.replace('\n', ' ')}")
                    response.close()
                    merker.abgelehnt(config.model)
                    mitWerkzeugen = false
                    continue
                }
                if (response.isSuccessful && mitWerkzeugen) merker.angenommen(config.model)
                break
            }

            response.use { r ->
                // Diagnose: der gesprochene Fehlersatz nennt nur den Code, und ein
                // Unterlauf der Wiedergabe kann ihn unhoerbar machen. Der Grund steht
                // fast immer im Fehlertext des Dienstes ("model_decommissioned",
                // "invalid_api_key"), deshalb hier ins Log -- ohne den Schluessel.
                if (!r.isSuccessful) {
                    val grund = runCatching { r.peekBody(400).string() }.getOrDefault("")
                    Log.w(
                        DIAG,
                        "HTTP ${r.code} von ${config.provider.name} " +
                            "(Modell ${config.model}): ${grund.replace('\n', ' ')}",
                    )
                }
                when {
                    r.code == 429 -> throw BrainError.QuotaReached()
                    !r.isSuccessful -> throw BrainError.Upstream(r.code)
                }
                val source = r.body?.source() ?: throw BrainError.Upstream(r.code)
                var zeilen = 0
                var zeichen = 0
                // Diagnose 22.08.2026: compound-mini lieferte 76.000 Zeichen in 33 Zeilen und
                // daraus null Inhalt. Welche Felder ankommen, sagt keine Doku -- also messen.
                val felder = linkedSetOf<String>()
                var schluss: String? = null
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    zeilen++
                    zeichen += line.length
                    if (line.startsWith("data:")) {
                        runCatching {
                            val wahl = Json.parseToJsonElement(line.removePrefix("data:").trim())
                                .jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                            wahl?.get("delta")?.jsonObject?.keys?.let { felder += it }
                            wahl?.get("finish_reason")?.jsonPrimitive?.contentOrNull
                                ?.let { schluss = it }
                        }
                    }
                    emit(line)
                }
                Log.i(
                    DIAG,
                    "Strom beendet: $zeilen Zeilen, $zeichen Zeichen, " +
                        "delta-Felder=$felder, finish_reason=$schluss",
                )
            }
        }

    private fun buildBody(history: List<ChatMessage>, werkzeuge: List<ToolSpec>): JsonObject = JsonObject(
        buildMap {
            put("model", JsonPrimitive(config.model))
            put("stream", JsonPrimitive(true))
            if (werkzeuge.isNotEmpty()) {
                put("tools", werkzeugeAlsJson(werkzeuge))
                put("tool_choice", JsonPrimitive("auto"))
            }
            put(
                "messages",
                JsonArray(
                    history.map { m ->
                        JsonObject(
                            mapOf(
                                "role" to JsonPrimitive(m.role.name.lowercase()),
                                "content" to JsonPrimitive(m.content),
                            ),
                        )
                    },
                ),
            )
        },
    )

    private companion object {
        const val DIAG = "JarvisBrain"

        // Gilt fuer alle Gespraeche bis zum App-Neustart.
        val merker = WerkzeugMerker()

        // Ein Client fuer alle Anfragen: die Verbindung bleibt zwischen zwei
        // Fragen offen. Je Gespraech neu gebaut, zahlte jede erste Frage den
        // vollen Verbindungsaufbau -- und der Zeitvergleich mit Claude, dessen
        // Client ebenfalls wiederverwendet wird, waere schief.
        private val gemeinsam by lazy {
            OkHttpClient.Builder()
                .dns(Ipv4FirstDns())
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        fun defaultClient(): OkHttpClient = gemeinsam
    }
}
