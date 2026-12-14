package org.phioster.jarvis.brain

enum class Provider(
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
) {
    GROQ(
        label = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        // Groq hat llama-3.1-8b-instant am 16.08.2026 abgeschaltet; die App bekam
        // danach nur noch HTTP 404. Nachfolger laut Groqs eigener Empfehlung, und
        // mit ~1000 Token/s das schnellste Produktionsmodell -- was hier zaehlt,
        // weil die Antwort in unter 1,5 s klingen soll.
        defaultModel = "openai/gpt-oss-20b",
    ),
    GEMINI(
        label = "Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.0-flash",
    ),
    ANTHROPIC(
        label = "Claude",
        // Kein OpenAI-kompatibler Endpunkt: Claude laeuft ueber die
        // Messages-API mit eigenem Anschluss (AnthropicBrain).
        defaultBaseUrl = "https://api.anthropic.com",
        // Das schnellste und guenstigste Modell -- passt zu kurzen Sprachantworten.
        defaultModel = "claude-haiku-5-5",
    );

    fun defaults(apiKey: String = "") =
        BrainConfig(this, defaultBaseUrl, defaultModel, apiKey)
}

data class BrainConfig(
    val provider: Provider,
    val baseUrl: String,
    val model: String,
    val apiKey: String,
)

/**
 * Der Modellname aus den Einstellungen, oder der Standard des Anbieters.
 *
 * Steht der Name nur im Code, legt jede Abkuendigung des Anbieters die App still,
 * bis jemand neu baut -- genau das passierte am 22.08.2026. Leer heisst deshalb
 * ausdruecklich "nimm den Standard", nicht "frag ohne Modell an".
 */
fun modelOrDefault(stored: String?, provider: Provider): String =
    stored?.trim().orEmpty().ifBlank { provider.defaultModel }
