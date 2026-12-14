package org.phioster.jarvis.brain

/**
 * Sammelt den Token-Strom des Backends und gibt vollstaendige Saetze heraus,
 * sobald sie feststehen. Dadurch kann die Stimme schon sprechen, waehrend das
 * Backend noch schreibt.
 *
 * Ein Satzzeichen trennt nur, wenn danach ein Leerzeichen folgt. Das erledigt
 * Dezimalzahlen und Uhrzeiten (3.14, 17.30) von allein. Zusaetzlich trennen
 * Abkuerzungen und Einzelbuchstaben nicht ("Dr.", "z. B.").
 *
 * ERSTER ABSCHNITT KUeRZER: gemessen auf dem Geraet (Modell "high", RTF
 * stabil 0,62) braucht ein ~165 Zeichen langer erster Satz rund 4,6 s
 * Synthese, bevor ueberhaupt der erste Ton erklingt -- bei RTF 0,62
 * entsprechen dagegen nur ~50 Zeichen rund 1,2 s Synthese. Der erste Ton
 * kommt also rund 3,4 s frueher, wenn der allererste herausgegebene
 * Abschnitt an einer deutlich niedrigeren Notabtrennungsgrenze abgeschnitten
 * wird. Die Warteschlange (siehe PiperVoice) fuellt den Rest danach
 * nahtlos nach, weil ab dann wieder Vorlauf da ist -- deshalb gilt die
 * kuerzere Grenze nur fuer den ersten Abschnitt, nicht dauerhaft.
 */
class SentenceSplitter(
    private val maxChars: Int = 180,
    private val ersteMaxChars: Int = 60,
) {

    private val buf = StringBuilder()

    // Solange noch kein Abschnitt herausgegeben wurde, gilt bei der
    // Notabtrennung `ersteMaxChars` statt `maxChars`. Zaehlt auch dann als
    // "ausgegeben", wenn ein regulaeres Satzzeichen (nicht die
    // Notabtrennung) den ersten Abschnitt erzeugt hat.
    private var erstenAbschnittAusgegeben = false

    fun push(chunk: String): List<String> {
        buf.append(chunk)
        val out = mutableListOf<String>()
        while (true) {
            val cut = findCut() ?: break
            val satz = buf.substring(0, cut).trim()
            buf.delete(0, cut)
            if (satz.isNotEmpty()) {
                out += satz
                erstenAbschnittAusgegeben = true
            }
        }
        return out
    }

    /** Gibt den Rest heraus und leert den Puffer. */
    fun flush(): String? {
        val rest = buf.toString().trim()
        buf.setLength(0)
        return rest.ifEmpty { null }
    }

    private fun findCut(): Int? {
        for (i in buf.indices) {
            val c = buf[i]
            if (c != '.' && c != '!' && c != '?') continue
            // Ohne folgendes Zeichen wissen wir noch nicht, ob der Satz endet.
            if (i + 1 >= buf.length) continue
            if (!buf[i + 1].isWhitespace()) continue
            if (c == '.' && !punktBeendetSatz(i)) continue
            return i + 1
        }
        // minOf statt schlicht ersteMaxChars: ein Aufrufer, der (wie der Test
        // fuer die Notabtrennung) selbst ein kleineres maxChars vorgibt, darf
        // durch den neuen Parameter nicht ploetzlich eine groessere erste
        // Grenze bekommen -- ersteMaxChars soll den ersten Abschnitt nur
        // verkuerzen koennen, nie verlaengern.
        val grenze = if (erstenAbschnittAusgegeben) maxChars else minOf(ersteMaxChars, maxChars)
        if (buf.length >= grenze) {
            val komma = buf.lastIndexOf(",", grenze - 1)
            if (komma > 0) return komma + 1
            val leer = buf.lastIndexOf(" ", grenze - 1)
            if (leer > 0) return leer + 1
        }
        return null
    }

    private fun punktBeendetSatz(punkt: Int): Boolean {
        var start = punkt
        while (start > 0 && buf[start - 1].isLetterOrDigit()) start--
        val token = buf.substring(start, punkt)
        if (token.length <= 1) return false
        // Ziffern vor dem Punkt: deutsche Ordnungszahl ("am 12. August") oder
        // Jahreszahl. Beides darf nicht getrennt werden. Ein dadurch verpasstes
        // echtes Satzende ("Im Jahr 1990. Danach ...") kostet nur eine spaetere
        // Trennung; eine Pause mitten im Datum waere dagegen hoerbar falsch.
        if (token.all { it.isDigit() }) return false
        if (token.lowercase() in ABKUERZUNGEN) return false
        return true
    }

    private companion object {
        val ABKUERZUNGEN = setOf(
            "dr", "prof", "hr", "fr", "nr", "st", "bzw", "ca", "usw", "etc",
            "ggf", "inkl", "exkl", "max", "min", "evtl", "vgl", "sog", "zzgl",
            "abs", "bspw", "ehem", "geb", "gest", "jhd", "mind", "urspr", "zzt",
        )
    }
}
