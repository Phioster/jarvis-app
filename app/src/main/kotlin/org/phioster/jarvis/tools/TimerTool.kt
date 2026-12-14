package org.phioster.jarvis.tools

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

/**
 * Timer und Wecker sind ein Android-Intent, keine eigene Uhr.
 *
 * Der Vorteil ist der Punkt der Sache: der Timer laeuft in der System-Uhr weiter,
 * auch wenn Jarvis beendet wird. Kein Netz, kein Dienst, kein eigener Zustand.
 */
class TimerTool(
    private val context: Context,
    private val phrasing: Phrasing = Phrasing(),
) : Tool {

    override val spec = ToolSpec(
        name = "timer",
        beschreibung = "Stellt einen Timer über eine Dauer in Sekunden.",
        schema = """
            {"type":"object",
             "properties":{"sekunden":{"type":"integer","description":"Dauer in Sekunden"}},
             "required":["sekunden"]}
        """.trimIndent(),
        fristMs = 1_000L,
    )

    override suspend fun run(args: Map<String, String>): ToolResult {
        val sekunden = args["sekunden"]?.toIntOrNull()
            ?: return ToolResult.Fehlschlag("Ich habe keine Dauer verstanden.")
        // Zweite Absicherung: der Router laesst heute keine Null durch, aber mit
        // Function-Calling kaeme spaeter eine zweite Quelle fuer Argumente dazu.
        if (sekunden <= 0) return ToolResult.Fehlschlag("Eine Dauer von null Sekunden kann ich nicht stellen.")
        // Android nennt 1..86400 Sekunden (24 Stunden) als gueltigen Bereich fuer
        // ACTION_SET_TIMER. Darueber bestaetigt die App etwas, das die Uhr-App
        // gar nicht annimmt.
        if (sekunden > 86_400) return ToolResult.Fehlschlag("So lange kann ich keinen Timer stellen.")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, sekunden)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            ToolResult.Erfolg(phrasing.variante(bestaetigung(sekunden)))
        } catch (e: ActivityNotFoundException) {
            ToolResult.Fehlschlag("Ich finde keine Uhr-App auf dem Handy.")
        }
    }

    private fun bestaetigung(sekunden: Int): List<String> {
        val dauer = dauerInWorten(sekunden)
        return listOf(
            "Timer über $dauer läuft.",
            "Ist gestellt, $dauer.",
            "Alles klar, $dauer ab jetzt.",
        )
    }
}

/**
 * Der Wecker braucht eine Uhrzeit, der Timer eine Dauer -- deshalb zwei Werkzeuge
 * und nicht eins mit einem Schalter.
 */
class AlarmTool(
    private val context: Context,
    private val phrasing: Phrasing = Phrasing(),
) : Tool {

    override val spec = ToolSpec(
        name = "wecker",
        beschreibung = "Stellt einen Wecker auf eine Uhrzeit.",
        schema = """
            {"type":"object",
             "properties":{
               "stunde":{"type":"integer","minimum":0,"maximum":23},
               "minute":{"type":"integer","minimum":0,"maximum":59}},
             "required":["stunde"]}
        """.trimIndent(),
        fristMs = 1_000L,
    )

    override suspend fun run(args: Map<String, String>): ToolResult {
        val stunde = args["stunde"]?.toIntOrNull()
            ?: return ToolResult.Fehlschlag("Ich habe keine Uhrzeit verstanden.")
        val minute = args["minute"]?.toIntOrNull() ?: 0
        // Zweite Absicherung, wie beim Timer: der Router laesst heute keine
        // ungueltige Uhrzeit durch, aber mit Function-Calling kaeme spaeter eine
        // zweite Quelle fuer Argumente dazu.
        if (stunde !in 0..23 || minute !in 0..59) {
            return ToolResult.Fehlschlag("Das ist keine Uhrzeit, die ich stellen kann.")
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, stunde)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            val zeit = "$stunde Uhr" + if (minute > 0) " $minute" else ""
            ToolResult.Erfolg(
                phrasing.variante(
                    listOf(
                        "Wecker auf $zeit steht.",
                        "Ist gestellt, $zeit.",
                        "Ich wecke dich um $zeit.",
                    ),
                ),
            )
        } catch (e: ActivityNotFoundException) {
            ToolResult.Fehlschlag("Ich finde keine Uhr-App auf dem Handy.")
        }
    }
}
