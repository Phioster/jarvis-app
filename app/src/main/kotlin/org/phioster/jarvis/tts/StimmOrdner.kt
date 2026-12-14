package org.phioster.jarvis.tts

/** Eine Datei im Stimmen-Ordner, so wie der Ordnerzugriff sie meldet. */
data class StimmDatei(val name: String, val groesse: Long, val geaendert: Long)

sealed interface OrdnerErgebnis {
    /**
     * [fingerabdruck] aendert sich genau dann, wenn eine der benutzten Dateien
     * getauscht wurde -- daran erkennt der Installer, ob neu eingelesen werden muss.
     */
    data class Ok(
        val modell: StimmDatei,
        val config: StimmDatei,
        val sprachdaten: StimmDatei?,
        val fingerabdruck: String,
    ) : OrdnerErgebnis

    /** [text] steht woertlich in der Statuszeile der Einstellungen. */
    data class Fehler(val text: String) : OrdnerErgebnis
}

/** Name der Sprachdaten im Ordner: espeak-ng-Daten samt eigenem Woerterbuch, passend zum Training. */
const val SPRACHDATEN_ZIP = "espeak-ng-data.zip"

/**
 * Prueft den Inhalt des Stimmen-Ordners: genau eine `*.onnx`, daneben die
 * gleichnamige `*.onnx.json`, wahlweise [SPRACHDATEN_ZIP]. Alles andere
 * (Notizen, halb kopierte `.part`-Dateien) wird uebersehen.
 */
fun pruefeStimmOrdner(dateien: List<StimmDatei>): OrdnerErgebnis {
    val modelle = dateien.filter { it.name.endsWith(".onnx", ignoreCase = true) }
    if (modelle.isEmpty()) return OrdnerErgebnis.Fehler("Im Ordner liegt keine Stimme (.onnx).")
    if (modelle.size > 1) {
        return OrdnerErgebnis.Fehler("Im Ordner liegen mehrere Stimmen: ${modelle.joinToString { it.name }}.")
    }
    val modell = modelle.single()
    if (modell.groesse <= 0) return OrdnerErgebnis.Fehler("${modell.name} ist leer.")
    val configName = modell.name + ".json"
    val config = dateien.firstOrNull { it.name.equals(configName, ignoreCase = true) }
        ?: return OrdnerErgebnis.Fehler("Die Begleitdatei $configName fehlt.")
    if (config.groesse <= 0) return OrdnerErgebnis.Fehler("${config.name} ist leer.")
    val sprachdaten = dateien.firstOrNull { it.name == SPRACHDATEN_ZIP && it.groesse > 0 }
    val abdruck = listOfNotNull(modell, config, sprachdaten)
        .joinToString(";") { "${it.name}|${it.groesse}|${it.geaendert}" }
    return OrdnerErgebnis.Ok(modell, config, sprachdaten, abdruck)
}
