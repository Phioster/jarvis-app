package org.phioster.jarvis.brain

/** Waehlt den Anschluss zum Anbieter: Claude spricht ein eigenes Protokoll, alle anderen das von OpenAI. */
fun brainFor(config: BrainConfig): Brain = when (config.provider) {
    Provider.ANTHROPIC -> AnthropicBrain(config)
    Provider.GROQ, Provider.GEMINI -> OpenAiCompatBrain(config)
}
