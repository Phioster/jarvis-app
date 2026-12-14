package org.phioster.jarvis.tools

/**
 * Alle Muster aller Werkzeuge an einer Stelle -- damit die Grundregel an einer
 * Stelle nachpruefbar ist:
 *
 *   Im Zweifel NICHT greifen. Ein Fehltreffer kapert eine Frage, die das Modell
 *   besser beantwortet haette. Ein verpasster Treffer kostet nur Geschwindigkeit.
 *
 * Deshalb greift der Timer nie ohne Dauer, der Wecker nie ohne Uhrzeit, und
 * die Werkstatt-Muster nur, wenn der ganze Satz aus Mass und Klasse besteht.
 */
class IntentRouter {

    fun route(utterance: String, getippt: Boolean = false): ToolCall? {
        // Zuerst die Werkstatt: dort zaehlt die Schreibweise des Nutzers.
        werkstatt(utterance, getippt)?.let { return it }
        val text = utterance.lowercase()
        // Eine Frage NACH einer Sache ist keine Bitte um sie. „Erklaer mir, wie
        // Temperatur gemessen wird" ist keine Wetterfrage, „wie funktioniert eine
        // Stoppuhr ueber 10 Sekunden" kein Timer-Auftrag.
        if (META.containsMatchIn(text)) return null
        timer(text)?.let { return it }
        wecker(text)?.let { return it }
        wetter(text)?.let { return it }
        return null
    }

    private fun timer(text: String): ToolCall? {
        // Diese beiden Werkzeuge haben eine Nebenwirkung. „Loesch den Timer fuer 10
        // Minuten" darf keinen Timer stellen. Bewusst OHNE „ab": „Timer 10 Minuten ab
        // jetzt" ist ein gueltiger Auftrag.
        if (NEGATION.containsMatchIn(text)) return null
        if (!TIMER_WORT.containsMatchIn(text)) return null
        // Eine Dauer von null ist kein Auftrag, sondern ein Verhoerer. Nicht greifen --
        // dann geht die Frage ans Modell, statt einen Timer ueber null Sekunden zu stellen.
        val sekunden = dauerInSekunden(text)?.takeIf { it > 0 } ?: return null
        return ToolCall("timer", mapOf("sekunden" to sekunden.toString()))
    }

    private fun wecker(text: String): ToolCall? {
        // Dieselbe Nebenwirkungs-Absicherung wie beim Timer.
        if (NEGATION.containsMatchIn(text)) return null
        if (!WECKER_WORT.containsMatchIn(text)) return null
        // „7 Uhr abends", „viertel vor 7", „halb 8", ein anderer Tag: das Muster
        // kennt nur Stunde und Minute. Alles andere rechnet das Modell um.
        if (WECKER_ZUSATZ.containsMatchIn(text) || UNBEKANNTER_TAG.containsMatchIn(text)) return null
        val t = UHRZEIT.find(text) ?: return null
        val stunde = t.groupValues[1].toInt()
        val minute = t.groupValues[2].toIntOrNull() ?: 0
        if (stunde > 23 || minute > 59) return null
        return ToolCall("wecker", mapOf("stunde" to "$stunde", "minute" to "$minute"))
    }

    private fun werkstatt(satz: String, getippt: Boolean): ToolCall? {
        fun klasse(k: String) = k.replace(" ", "")
        fun mitHerkunft(args: Map<String, String>) = if (getippt) args + ("getippt" to "ja") else args
        fun abmass(roh: String) = roh.lowercase().replace("minus", "-").replace("plus", "+")
            .replace('−', '-').replace('–', '-').replace(" ", "")
        fun mitte(m: MatchResult): ToolCall? {
            val a = abmass(m.groupValues[2])
            val b = abmass(m.groupValues[3])
            if (a == "0" && b == "0") return null
            return ToolCall("toleranzmitte", mapOf("nennmass" to m.groupValues[1], "abmass_oben" to a, "abmass_unten" to b))
        }
        // Mit dem Wort „Mitte" ist die Absicht klar. Ohne das Wort greift nur die
        // Schreibweise einer Zeichnung: Vorzeichen direkt an der Zahl und ein
        // Kommawert. „100 - 0,5 - 0,25" oder „10 minus 3,5 minus 2" sind Rechnungen.
        MITTE_WORT.matchEntire(satz)?.let { m -> mitte(m)?.let { return it } }
        MITTE_ZEICHNUNG.matchEntire(satz)?.let { m ->
            if (listOf(m.groupValues[2], m.groupValues[3]).any { ',' in it || '.' in it }) mitte(m)?.let { return it }
        }
        PASSUNG.matchEntire(satz)?.let { m ->
            return ToolCall(
                "passung",
                mapOf("nennmass" to m.groupValues[1], "bohrung" to klasse(m.groupValues[2]), "welle" to klasse(m.groupValues[3])),
            )
        }
        TOLERANZ.matchEntire(satz)?.let { m ->
            val args = mutableMapOf("nennmass" to m.groupValues[2], "klasse" to klasse(m.groupValues[3]))
            (m.groupValues[1].ifEmpty { m.groupValues[4] }).takeIf { it.isNotEmpty() }?.let { args["teil"] = it }
            return ToolCall("iso_toleranz", mitHerkunft(args))
        }
        GEWINDE.matchEntire(satz)?.let { m ->
            val steigung = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { "x$it" }.orEmpty()
            return ToolCall("gewinde", mapOf("bezeichnung" to "M${m.groupValues[1]}$steigung"))
        }
        return null
    }

    private fun wetter(text: String): ToolCall? {
        if (!WETTER_WORT.containsMatchIn(text)) return null
        // „Guten Morgen" ist ein Gruss, kein Tag. Muss raus, bevor nach dem Tag
        // gesucht wird -- sonst beantwortet er die Frage nach HEUTE fuer morgen.
        val ohneGruss = text.replace(GRUSS, " ")
        // Der Abruf holt zwei Tage. Jeder Tag, den wir nicht liefern koennen, wird
        // abgelehnt statt stillschweigend als „heute" beantwortet -- ein falscher Tag
        // sieht aus wie eine Antwort.
        if (UNBEKANNTER_TAG.containsMatchIn(ohneGruss)) return null
        // Ein ausdrueckliches „heute" schlaegt ein beilaeufiges „morgen".
        val tag = when {
            HEUTE.containsMatchIn(ohneGruss) -> "heute"
            MORGEN.containsMatchIn(ohneGruss) -> "morgen"
            else -> "heute"
        }
        val ohneTag = ohneGruss.replace(TAGESWORT, " ")
        val treffer = ORT.find(ohneTag)
        val ort = treffer?.let { (it.groupValues[1] + it.groupValues[2]).trim() }
        val args = mutableMapOf("tag" to tag)
        // STOPP_ORT filtert Artikel statt eines echten Ortsnamens aus.
        if (!ort.isNullOrBlank() && ort !in STOPP_ORT) args["ort"] = ort
        return ToolCall("wetter", args)
    }

    private companion object {
        val TIMER_WORT = Regex("""\b(timer|eieruhr|stoppuhr)\b""")
        val WECKER_WORT = Regex("""\bwecker\b|\bweck mich\b""")
        val WECKER_ZUSATZ = Regex("""\b(abends|nachmittags|mittags|nachts|halb|viertel|dreiviertel|vor|nach)\b""")

        // Die Ziffernschutze sind Absicht, aus demselben Grund wie in Zahlwoerter.kt:
        // ohne (?!\d) hinter der Minute macht „7 Uhr 305" stillschweigend 7:30.
        // Jetzt ist die Minute entweder gueltig oder gar nicht da.
        val UHRZEIT = Regex("""(?<!\d)(\d{1,2})(?!\d)\s*uhr(?:\s*(\d{1,2})(?!\d))?""")

        // Als einziges Werkzeug hatte das Wetter kein zweites Signal: „wie warm"
        // allein liess „Wie warm ist ein Backofen" zur Wetterfrage werden. Jetzt
        // muss das unpersoenliche „es" dabeistehen, und „temperatur" allein
        // genuegt nicht mehr.
        val WETTER_WORT = Regex(
            """\bwetter\b|\bregnet\b|\bregnen\b|\bschneit\b""" +
                """|wie warm (wird|ist) es\b|wie kalt (wird|ist) es\b""" +
                """|temperatur drau(ß|ss)en"""
        )
        val META = Regex("""\berklär|\berklaer|\bwas ist eigentlich\b|\bwas bedeutet\b|\bwie funktioniert\b""")
        val GRUSS = Regex("""\bguten morgen\b""")
        // Der Abruf holt zwei Tage. Jeder Tag, den wir nicht liefern koennen, wird
        // abgelehnt statt stillschweigend als „heute" beantwortet -- ein falscher Tag
        // sieht aus wie eine Antwort. Lookaround statt \b vor „übermorgen": Java
        // zaehlt Umlaute nicht zu den Wortzeichen, darum findet \b vor einem mit
        // Umlaut beginnenden Wort keine Grenze (dasselbe Problem, aus demselben
        // Grund wie in Zahlwoerter.kt).
        val UNBEKANNTER_TAG = Regex(
            """(?<![a-zäöüß])übermorgen(?![a-zäöüß])""" +
                """|\b(montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|wochenende)\b""" +
                """|\bnächste woche\b|\bnaechste woche\b|\bin \d+ tagen\b"""
        )
        val HEUTE = Regex("""\bheute\b""")
        val MORGEN = Regex("""\bmorgen\b""")
        val TAGESWORT = Regex("""\b(heute|morgen)\b""")
        // Ein Wort, Bindestriche erlaubt. Ein ZWEITES Wort nur nach einem bekannten
        // Ortspraefix -- sonst schluckt der Ort jedes Fuellwort, das dahinter steht
        // („in Hamburg gerade" wurde zu „hamburg gerade").
        val ORT = Regex(
            """\bin ((?:bad|sankt|st\.?|neu|alt|ober|unter|groß|klein|bergisch)\s+)?([a-zäöüß]+(?:-[a-zäöüß]+)*)"""
        )
        // Nach „in" steht oft ein Artikel statt eines Ortes. „der" an Open-Meteo zu
        // schicken liefert bestenfalls nichts und schlimmstenfalls das Wetter einer
        // fremden Stadt, die zufaellig so heisst.
        val STOPP_ORT = setOf(
            "der", "die", "das", "den", "dem", "des", "ein", "eine", "einem", "einen",
            "etwa", "welcher", "welchem", "dieser", "diesem", "meiner", "meinem", "unserer",
        )

        // Diese beiden Werkzeuge haben eine Nebenwirkung. „Loesch den Timer fuer 10
        // Minuten" darf keinen Timer stellen. Bewusst OHNE „ab": „Timer 10 Minuten ab
        // jetzt" ist ein gueltiger Auftrag.
        val NEGATION = Regex("""\b(aus|lösch|loesch|stopp|stoppe|beende|entferne|abbrechen|abschalten|abstellen)\b""")

        // Werkstatt. Diese Muster muessen den GANZEN Satz treffen: „25 H7" ist
        // eindeutig, „ich brauche 25 h7 Schrauben" ist es nicht. Klassen sind
        // ein Buchstabe oder JS, dann ein bis zwei Ziffern; der Spracherkenner
        // setzt gern ein Leerzeichen dazwischen.
        const val ZAHL = """(\d+(?:[.,]\d+)?)"""
        const val KLASSE = """((?:js|[a-hjkmnpr])\s?\d{1,2})"""
        const val TEIL = """(bohrung|welle|loch|zapfen)"""
        // Das Nennmass darf nicht mitten in einer Zahl enden: sonst wird aus
        // „250 minus 0,05" das Mass 25 mit den Abmassen 0 und -0,05.
        const val NENN = """(\d+(?:[.,]\d+)?)(?![\d.,])"""
        const val ABMASS = """((?:[+\-−–]|plus\s|minus\s)\s*\d+(?:[.,]\d+)?|0)"""
        const val ABMASS_GEKLEBT = """([+\-−–]\d+(?:[.,]\d+)?|0)"""
        val MITTE_WORT = Regex(
            """^\s*(?:toleranz)?mitte\s+(?:von\s+)?$NENN\s*(?:mm\s*)?$ABMASS\s*(?:/|und\s|\s)\s*$ABMASS\s*[.?!]?\s*$""",
            RegexOption.IGNORE_CASE,
        )
        val MITTE_ZEICHNUNG = Regex(
            """^\s*$NENN\s*(?:mm\s*)?$ABMASS_GEKLEBT\s*(?:/|\s)\s*$ABMASS_GEKLEBT\s*[.?!]?\s*$""",
            RegexOption.IGNORE_CASE,
        )
        val PASSUNG = Regex(
            """^\s*(?:passung\s+)?$ZAHL\s*$KLASSE\s*(?:/|\s)\s*$KLASSE\s*[.?!]?\s*$""",
            RegexOption.IGNORE_CASE,
        )
        val TOLERANZ = Regex(
            """^\s*(?:$TEIL\s+)?(?:toleranz\s+)?$ZAHL\s*$KLASSE(?:\s+$TEIL)?\s*[.?!]?\s*$""",
            RegexOption.IGNORE_CASE,
        )
        val GEWINDE = Regex(
            """^\s*(?:gewinde\s+)?m\s?$ZAHL(?:\s*(?:x|×|mal)\s*$ZAHL)?\s*[.?!]?\s*$""",
            RegexOption.IGNORE_CASE,
        )
    }
}
