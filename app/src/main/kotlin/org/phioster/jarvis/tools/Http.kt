package org.phioster.jarvis.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Ein Abruf, der garantiert endet.
 *
 * withTimeout in der ToolBox kann einen blockierenden Lesevorgang NICHT abschneiden --
 * Cancellation greift erst am naechsten Suspendierungspunkt. Die Fristen hier sind
 * deshalb die einzige echte Grenze, nicht die zweite Verteidigungslinie.
 *
 * Die Zahlen sind auf den schlimmsten Fall gerechnet: WeatherTool macht bei genanntem
 * Ort ZWEI Aufrufe nacheinander (erst den Ort nachschlagen, dann das Wetter holen).
 * 2 x 1,5 s = 3 s bleibt unter der Werkzeugfrist von 4 s. Mit 3 s je Aufruf waeren es
 * 6 s gewesen -- sechs Sekunden Schweigen in einem Sprachassistenten.
 */
fun werkzeugClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(1, TimeUnit.SECONDS)
    .readTimeout(1500, TimeUnit.MILLISECONDS)
    .callTimeout(1500, TimeUnit.MILLISECONDS)
    .build()

suspend fun holeText(client: OkHttpClient, url: String): String =
    withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { antwort ->
            if (!antwort.isSuccessful) error("HTTP ${antwort.code}")
            antwort.body?.string().orEmpty()
        }
    }
