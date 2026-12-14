package org.phioster.jarvis.brain

import android.util.Log
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.ThinkingConfigDisabled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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

    override fun reply(history: List<ChatMessage>): Flow<String> = flow {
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
            .build()

        Log.i(DIAG, "Anfrage an ${config.provider.name}, Modell ${config.model}")
        var textDa = false
        var abgelehnt = false
        try {
            client.messages().createStreaming(params).use { antwort ->
                for (ereignis in antwort) {
                    val text = ereignis.contentBlockDelta().orElse(null)?.delta()?.text()?.orElse(null)?.text()
                    if (!text.isNullOrEmpty()) {
                        textDa = textDa || text.isNotBlank()
                        emit(text)
                    }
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
        // Eine abgelehnte oder leere Antwort darf nicht als Schweigen enden.
        if (abgelehnt || !textDa) emit((if (textDa) " " else "") + CLAUDE_ABLEHNUNG)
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
