package org.phioster.jarvis.brain

import android.util.Log
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.ThinkingConfigDisabled
import com.anthropic.models.messages.Tool
import com.anthropic.models.messages.ToolChoiceAuto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.phioster.jarvis.tools.ToolSpec
import java.time.Duration

/**
 * Claude ueber die Messages-API (offizielles Anthropic-SDK, Streaming).
 *
 * Bewusst kein OpenAI-kompatibler Umweg: Systemtext, Rollenfolge, Fehler und
 * Abbruchgruende haben bei Claude eigene Formen (siehe [fuerClaude]).
 *
 * Nachdenken ist abgeschaltet: die Antwort wird vorgelesen, und der erste Satz
 * soll so schnell kommen wie moeglich. Modelle, die das Abschalten nicht
 * erlauben, lehnen die Anfrage mit Fehler 400 ab -- dann ein anderes Modell
 * in den Einstellungen eintragen.
 */
class AnthropicBrain(
    private val config: BrainConfig,
    private val client: AnthropicClient = clientFuer(config.apiKey),
) : Brain {

    override fun reply(history: List<ChatMessage>): Flow<String> =
        antworte(history, emptyList()).filterIsInstance<BrainStueck.Text>().map { it.text }

    override fun antworte(history: List<ChatMessage>, werkzeuge: List<ToolSpec>): Flow<BrainStueck> = flow {
        if (!schluesselBrauchbar(config.apiKey)) throw BrainError.NoKey()

        val anfrage = fuerClaude(history)
        val params = MessageCreateParams.builder()
            .model(config.model)
            .maxTokens(MAX_TOKENS)
            .thinking(ThinkingConfigDisabled.builder().build())
            .apply { anfrage.system?.let { system(it) } }
            .apply {
                anfrage.nachrichten.forEach { m ->
                    if (m.role == Role.ASSISTANT) addAssistantMessage(m.content) else addUserMessage(m.content)
                }
            }
            .apply {
                if (werkzeuge.isNotEmpty()) {
                    werkzeuge.forEach { w ->
                        val (felder, pflicht) = schemaFuerClaude(w.schema)
                        addTool(
                            Tool.builder()
                                .name(w.name)
                                .description(w.beschreibung)
                                .inputSchema(
                                    Tool.InputSchema.builder()
                                        .properties(JsonValue.from(felder))
                                        .required(pflicht)
                                        .build(),
                                )
                                .build(),
                        )
                    }
                    // Es laeuft nur EIN Werkzeug je Frage -- also gar nicht erst
                    // mehrere anbieten lassen.
                    toolChoice(ToolChoiceAuto.builder().disableParallelToolUse(true).build())
                }
            }
            .build()

        Log.i(DIAG, "Anfrage an ${config.provider.name}, Modell ${config.model}, Werkzeuge=${werkzeuge.size}")
        var textDa = false
        var abgelehnt = false
        val sammler = AufrufSammler()
        try {
            client.messages().createStreaming(params).use { antwort ->
                for (ereignis in antwort) {
                    // Beginn eines Werkzeugaufrufs: der Name steht im Blockstart,
                    // die Argumente folgen als JSON-Teilstuecke unter demselben Index.
                    ereignis.contentBlockStart().orElse(null)?.let { start ->
                        start.contentBlock().toolUse().orElse(null)?.let { sammler.name(start.index().toInt(), it.name()) }
                    }
                    val delta = ereignis.contentBlockDelta().orElse(null)
                    val text = delta?.delta()?.text()?.orElse(null)?.text()
                    if (!text.isNullOrEmpty()) {
                        textDa = textDa || text.isNotBlank()
                        emit(BrainStueck.Text(text))
                    }
                    delta?.delta()?.inputJson()?.orElse(null)?.let { sammler.argumente(delta.index().toInt(), it.partialJson()) }
                    val grund = ereignis.messageDelta().orElse(null)?.delta()?.stopReason()?.orElse(null)
                    if (grund != null) {
                        Log.i(DIAG, "Antwort beendet: ${grund.asString()}")
                        if (grund == StopReason.REFUSAL) abgelehnt = true
                    }
                }
            }
        } catch (e: RateLimitException) {
            Log.w(DIAG, "Claude: Kontingent (429)")
            throw BrainError.QuotaReached()
        } catch (e: AnthropicServiceException) {
            // Nur Status und Fehlerart -- nie Anfrage-Inhalt oder Schluessel.
            Log.w(DIAG, "Claude: HTTP ${e.statusCode()} ${e.javaClass.simpleName}")
            throw BrainError.Upstream(e.statusCode())
        } catch (e: AnthropicIoException) {
            Log.w(DIAG, "Claude: Verbindung gescheitert: ${e.cause?.javaClass?.simpleName}")
            throw BrainError.Offline()
        } catch (e: AnthropicException) {
            Log.w(DIAG, "Claude: ${e.javaClass.simpleName}")
            throw BrainError.Upstream(0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Auch alles Unerwartete nur mit Klassennamen: der Text einer fremden
            // Ausnahme wuerde sonst vorgelesen und koennte Anfrage-Details enthalten.
            Log.w(DIAG, "Claude: ${e.javaClass.simpleName}")
            throw BrainError.Upstream(0)
        }
        val aufruf = sammler.ersterAufruf()
        if (aufruf != null && !abgelehnt) {
            emit(BrainStueck.Aufruf(aufruf))
            return@flow
        }
        // Eine abgelehnte oder leere Antwort darf nicht als Schweigen enden.
        if (abgelehnt || !textDa) emit(BrainStueck.Text((if (textDa) " " else "") + CLAUDE_ABLEHNUNG))
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val DIAG = "JarvisBrain"

        /** Reicht fuer mehrere gesprochene Absaetze; begrenzt eine entgleiste Antwort. */
        const val MAX_TOKENS = 1024L

        private var letzterSchluessel: String? = null
        private var letzterClient: AnthropicClient? = null

        /**
         * Ein Client je Schluessel, ueber Anfragen hinweg: so bleibt die
         * Verbindung offen und die zweite Frage spart den Verbindungsaufbau.
         */
        @Synchronized
        fun clientFuer(apiKey: String): AnthropicClient {
            letzterClient?.takeIf { letzterSchluessel == apiKey }?.let { return it }
            return AnthropicOkHttpClient.builder()
                .apiKey(apiKey.ifBlank { "fehlt" })
                .timeout(Duration.ofSeconds(60))
                .maxRetries(1)
                .build()
                .also { letzterClient = it; letzterSchluessel = apiKey }
        }
    }
}
