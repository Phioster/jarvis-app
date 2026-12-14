package org.phioster.jarvis.tts

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.zip.ZipInputStream

/** Was die Einstellungen ueber die Stimme anzeigen. */
sealed interface StimmStatus {
    /**
     * Eine Piper-Stimme liegt fertig in [verzeichnis]. [hinweis] nennt den
     * Grund, wenn der Ordner gerade nicht (oder nicht sauber) lesbar war und
     * deshalb die zuletzt eingelesene Stimme weiter benutzt wird.
     */
    data class Aktiv(val verzeichnis: File, val name: String, val abdruck: String, val hinweis: String?) : StimmStatus

    /** Keine Piper-Stimme vorhanden; die App spricht mit der Systemstimme. */
    data class Keine(val grund: String) : StimmStatus
}

/**
 * Liest die Piper-Stimme aus einem Ordner auf dem Handy ein.
 *
 * Die Stimme ist privat und steckt deshalb weder in der APK noch hinter
 * einer Adresse im Netz: der Nutzer waehlt einmal einen Ordner (z. B.
 * `Download/Jarvis-Stimme`), und die App kopiert von dort in ihren eigenen
 * Speicher. Erwartet werden genau eine `*.onnx`, die gleichnamige
 * `*.onnx.json` und wahlweise [SPRACHDATEN_ZIP] (siehe [pruefeStimmOrdner]).
 *
 * Aus den kopierten Dateien entstehen zwei abgeleitete Dinge:
 * - `tokens.txt` aus der `phoneme_id_map` der Begleitdatei (siehe
 *   [erzeugeTokens]) -- eine fremde Tabelle mit anderer Laenge laesst
 *   sherpa-onnx nativ ausserhalb der Symboltabelle zugreifen.
 * - ONNX-Metadaten am Ende von `model.onnx` (siehe
 *   [ergaenzeOnnxMetadatenFallsNoetig]).
 *
 * `espeak-ng-data/` kommt aus [SPRACHDATEN_ZIP] des Ordners: das sind die
 * espeak-ng-Daten, mit denen die Stimme trainiert wurde, samt eigenem
 * Woerterbuch fuer englische Begriffe. Das Paket aus der sherpa-onnx-Release
 * ist aelter (kurzes ue kommt dort als anderer Laut heraus) und dient nur
 * als Rueckfall, wenn das Zip im Ordner fehlt.
 *
 * Wann neu eingelesen wird, entscheidet der Fingerabdruck des Ordners
 * (Namen, Groessen, Aenderungszeiten); er steht nach Erfolg in `modell.id`.
 */
class VoiceModelInstaller(
    private val context: Context,
    private val ordnerUri: String?,
    private val client: OkHttpClient = OkHttpClient(),
) {
    private val dir get() = File(context.filesDir, "voice")

    suspend fun ensureInstalled(): StimmStatus = withContext(Dispatchers.IO) {
        Log.i(TAG, "ensureInstalled start, dir=${dir.absolutePath}, ordner gewaehlt=${ordnerUri != null}")
        dir.mkdirs()
        // Reste eines vorherigen, abgebrochenen Laufs wegraeumen.
        dir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.deleteRecursively() }
        // Stimmen aus frueheren App-Versionen (heruntergeladen, Markierung
        // ohne Fingerabdruck) gelten nicht mehr.
        val marke = gespeicherterAbdruck()
        if (marke != null && '|' !in marke) {
            Log.i(TAG, "alte heruntergeladene Stimme verworfen (Markierung=$marke)")
            verwirfInstallation()
        }

        val status = runCatching { liesEin() }.getOrElse {
            Log.e(TAG, "Einlesen fehlgeschlagen", it)
            bisherigeOder("Einlesen fehlgeschlagen: ${it.message ?: it::class.simpleName}")
        }
        Log.i(TAG, "ensureInstalled Ergebnis: $status")
        status
    }

    private fun liesEin(): StimmStatus {
        if (ordnerUri.isNullOrBlank()) return bisherigeOder("Kein Stimmen-Ordner gewählt.")
        val baum = Uri.parse(ordnerUri)
        val eintraege = runCatching { listeOrdner(baum) }.getOrElse {
            Log.w(TAG, "Ordner nicht lesbar", it)
            return bisherigeOder("Der Stimmen-Ordner ist nicht lesbar. Bitte neu wählen.")
        }
        val ergebnis = pruefeStimmOrdner(eintraege.map { it.datei })
        if (ergebnis is OrdnerErgebnis.Fehler) return bisherigeOder(ergebnis.text)
        ergebnis as OrdnerErgebnis.Ok
        fun uri(d: StimmDatei) = eintraege.first { it.datei == d }.uri

        if (gespeicherterAbdruck() == ergebnis.fingerabdruck && istVollstaendig()) {
            return StimmStatus.Aktiv(dir, ergebnis.modell.name, ergebnis.fingerabdruck, null)
        }

        // 1) Alles nach ".part" holen und pruefen. Bis hierher bleibt eine
        //    bisher aktive Stimme unberuehrt.
        val modellTemp = File(dir, "model.onnx.part")
        val configTemp = File(dir, "model.onnx.json.part")
        val espeakTemp = File(dir, "espeak-ng-data.part")
        try {
            kopiere(uri(ergebnis.config), configTemp, ergebnis.config)
            if (!istPiperConfig(configTemp.readText())) {
                return aufgeraeumt("${ergebnis.config.name} ist keine Piper-Begleitdatei.", modellTemp, configTemp, espeakTemp)
            }
            kopiere(uri(ergebnis.modell), modellTemp, ergebnis.modell)
            ergebnis.sprachdaten?.let { zip ->
                oeffne(uri(zip)).use { entpacke(it, espeakTemp) }
                if (File(espeakTemp, "phontab").length() <= 0) {
                    return aufgeraeumt("$SPRACHDATEN_ZIP enthält keine espeak-Daten.", modellTemp, configTemp, espeakTemp)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Kopieren aus dem Ordner fehlgeschlagen", e)
            return aufgeraeumt("Kopieren aus dem Ordner fehlgeschlagen.", modellTemp, configTemp, espeakTemp)
        }

        // 2) Umstellen. Die Markierung faellt zuerst, damit ein Abbruch
        //    mittendrin beim naechsten Start als "unvollstaendig" gilt.
        val vorher = gespeicherterAbdruck()
        modellIdDatei().delete()
        File(dir, "tokens.txt").delete()
        ersetze(modellTemp, File(dir, "model.onnx"))
        ersetze(configTemp, File(dir, "model.onnx.json"))
        var hinweis: String? = null
        if (ergebnis.sprachdaten != null) {
            val ziel = File(dir, "espeak-ng-data")
            ziel.deleteRecursively()
            check(espeakTemp.renameTo(ziel)) { "Umbenennen fehlgeschlagen: $ziel" }
        } else {
            // Lagen bisher die Sprachdaten aus einem Ordner-Zip da (oder ist das
            // unklar), duerfen sie nicht als "Standard" liegen bleiben.
            if (vorher == null || SPRACHDATEN_ZIP in vorher) File(dir, "espeak-ng-data").deleteRecursively()
            ladeEspeakNgData()
            hinweis = "$SPRACHDATEN_ZIP fehlt im Ordner, Standard-Sprachdaten benutzt."
        }
        erzeugeTokens()
        ergaenzeOnnxMetadatenFallsNoetig()
        schreibeAbdruck(ergebnis.fingerabdruck)
        check(istVollstaendig()) { "Stimme nach dem Einlesen unvollständig" }
        return StimmStatus.Aktiv(dir, ergebnis.modell.name, ergebnis.fingerabdruck, hinweis)
    }

    /** Die zuletzt eingelesene Stimme mit [grund] als Hinweis, oder [StimmStatus.Keine]. */
    private fun bisherigeOder(grund: String): StimmStatus {
        val abdruck = gespeicherterAbdruck()
        return if (abdruck != null && istVollstaendig()) {
            StimmStatus.Aktiv(dir, abdruck.substringBefore('|'), abdruck, grund)
        } else {
            StimmStatus.Keine(grund)
        }
    }

    private fun aufgeraeumt(grund: String, vararg temp: File): StimmStatus {
        temp.forEach { it.deleteRecursively() }
        return bisherigeOder(grund)
    }

    private fun verwirfInstallation() {
        listOf("model.onnx", "model.onnx.json", "tokens.txt", "modell.id").forEach { File(dir, it).delete() }
        File(dir, "espeak-ng-data").deleteRecursively()
    }

    private class Eintrag(val datei: StimmDatei, val uri: Uri)

    /** Listet die Dateien direkt im gewaehlten Ordner (keine Unterordner). */
    private fun listeOrdner(baum: Uri): List<Eintrag> {
        val kinder = DocumentsContract.buildChildDocumentsUriUsingTree(baum, DocumentsContract.getTreeDocumentId(baum))
        val spalten = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val liste = mutableListOf<Eintrag>()
        val cursor = context.contentResolver.query(kinder, spalten, null, null, null)
            ?: error("Ordner lieferte keine Liste")
        cursor.use { c ->
            while (c.moveToNext()) {
                if (c.getString(4) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                val name = c.getString(1) ?: continue
                val datei = StimmDatei(name, if (c.isNull(2)) 0L else c.getLong(2), if (c.isNull(3)) 0L else c.getLong(3))
                liste += Eintrag(datei, DocumentsContract.buildDocumentUriUsingTree(baum, c.getString(0)))
            }
        }
        return liste
    }

    private fun oeffne(uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: error("Datei nicht lesbar: $uri")

    /**
     * Kopiert nach [temp] und prueft die Laenge gegen die Angabe des
     * Ordners: wird die Datei gerade noch geschrieben, passt sie nicht.
     */
    private fun kopiere(uri: Uri, temp: File, datei: StimmDatei) {
        oeffne(uri).use { ein -> temp.outputStream().use { aus -> ein.copyTo(aus) } }
        check(temp.length() > 0 && temp.length() == datei.groesse) {
            "Unvollstaendig: ${datei.name} (${temp.length()} von ${datei.groesse} Bytes)"
        }
    }

    private fun ersetze(temp: File, ziel: File) {
        ziel.delete()
        check(temp.renameTo(ziel)) { "Umbenennen fehlgeschlagen: $ziel" }
    }

    private fun istVollstaendig(): Boolean {
        val dateienDa = File(dir, "model.onnx").length() > 0 && File(dir, "model.onnx.json").length() > 0
        val espeakDa = File(dir, "espeak-ng-data/phontab").length() > 0
        return dateienDa && espeakDa && tokensPassenZurTabelle() && onnxMetadatenVorhanden()
    }

    private fun modellIdDatei(): File = File(dir, "modell.id")

    private fun gespeicherterAbdruck(): String? =
        runCatching { modellIdDatei().readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** Wird zuletzt geschrieben, erst wenn alles andere steht. */
    private fun schreibeAbdruck(abdruck: String) {
        val temp = File(dir, "modell.id.part")
        temp.writeText(abdruck)
        ersetze(temp, modellIdDatei())
    }

    /**
     * Schreibt tokens.txt aus der Lauttabelle der Begleitdatei (siehe
     * [tokensAus]) -- nie eine fremde Tabelle: passt sie nicht zum Modell,
     * greift sherpa-onnx nativ daneben und beendet den Prozess.
     */
    private fun erzeugeTokens() {
        val temp = File(dir, "tokens.txt.part")
        temp.writeText(tokensAus(File(dir, "model.onnx.json").readText()))
        ersetze(temp, File(dir, "tokens.txt"))
        Log.i(TAG, "erzeugeTokens fertig")
    }

    /**
     * Selbstheilung: weicht eine vorhandene tokens.txt von dem ab, was die
     * Begleitdatei verlangt (z. B. aus einer frueheren App-Fassung), gilt
     * die Installation als unvollstaendig und wird neu eingelesen.
     */
    private fun tokensPassenZurTabelle(): Boolean = runCatching {
        File(dir, "tokens.txt").readText() == tokensAus(File(dir, "model.onnx.json").readText())
    }.getOrDefault(false)

    private fun konfigJson(): JsonObject =
        Json.parseToJsonElement(File(dir, "model.onnx.json").readText()).jsonObject

    /**
     * sherpa-onnx wurde nicht fuer dieses Modell gebaut, sondern liest beim
     * Laden von VITS-Modellen zwingend `sample_rate` (und weitere Felder) aus
     * den **ONNX-Metadaten** von `model.onnx` selbst (`metadata_props` im
     * `ModelProto`, siehe `offline-tts-vits-model.cc:Init`). Fehlt der
     * Schluessel, ruft sherpa-onnx nativ `exit()` -- der Prozess stirbt ohne
     * Java-Ausnahme, ohne Tombstone, ohne Eintrag im Absturzregister. Genau
     * das ist am Geraet passiert: die letzte Logzeile vor dem Tod war
     * "'sample_rate' does not exist in the metadata".
     *
     * Das Jarvis-Modell (ufozone) ist aber fuer `speaches` gepackt, das seine
     * Konfiguration komplett aus `config.json` (hier `model.onnx.json`) liest
     * -- das Modell selbst traegt darum **keine** ONNX-Metadaten. Das
     * sherpa-taugliche Thorsten-Modell zum Vergleich hat genau sieben
     * Eintraege (model_type, comment, language, voice, has_espeak,
     * n_speakers, sample_rate); dieselben sieben haengen wir hier nach dem
     * Download an.
     *
     * ONNX ist Protobuf, `metadata_props` ist Feld 14 von `ModelProto` und
     * *wiederholt* -- ein wiederholtes Feld darf man an eine bereits
     * serialisierte Nachricht anhaengen, der Parser sammelt alle Vorkommen
     * ein. Das Anhaengen dieser 127 Byte an `model.onnx` wurde am echten
     * Geraet von Hand verifiziert (App laeuft danach durch); diese Funktion
     * setzt genau das um, mit den Werten aus `model.onnx.json` statt fest
     * verdrahtet, damit es bei einem Modellwechsel weiter stimmt.
     *
     * Wird genau einmal angehaengt: [onnxMetadatenVorhanden] prueft vorher,
     * ob der Schluessel `sample_rate` schon in den letzten Bytes der Datei
     * steht. Zweimal anhaengen wuerde doppelte Schluessel erzeugen.
     */
    private fun ergaenzeOnnxMetadatenFallsNoetig() {
        Log.i(TAG, "ergaenzeOnnxMetadatenFallsNoetig start")
        val onnx = File(dir, "model.onnx")
        if (onnx.length() <= 0 || onnxMetadatenVorhanden()) {
            Log.i(TAG, "ergaenzeOnnxMetadatenFallsNoetig: nicht noetig")
            return
        }
        val anhang = onnxMetadaten().fold(ByteArray(0)) { acc, (k, v) -> acc + kodiereMetadataEintrag(k, v) }
        onnx.appendBytes(anhang)
        Log.i(TAG, "ergaenzeOnnxMetadatenFallsNoetig: ${anhang.size} Bytes angehaengt")
    }

    /**
     * Prueft die letzten Bytes von model.onnx auf den Schluessel
     * "sample_rate" statt die ganze ~60-MB-Datei zu lesen -- die Metadaten
     * stehen (egal ob vom Modellersteller oder von uns) am Ende der Datei.
     */
    private fun onnxMetadatenVorhanden(): Boolean {
        val onnx = File(dir, "model.onnx")
        val laenge = onnx.length()
        if (laenge <= 0) return false
        val lesen = minOf(500L, laenge).toInt()
        val puffer = ByteArray(lesen)
        RandomAccessFile(onnx, "r").use { raf ->
            raf.seek(laenge - lesen)
            raf.readFully(puffer)
        }
        return String(puffer, Charsets.ISO_8859_1).contains("sample_rate")
    }

    /**
     * Liest die fehlenden ONNX-Metadaten aus model.onnx.json ab, statt sie
     * fest zu verdrahten -- bleibt so richtig, falls das Modell einmal
     * ausgetauscht wird. Fehlt ein Wert in der Konfiguration, bricht dies mit
     * einer aussagekraeftigen Ausnahme ab statt einen Platzhalter zu
     * schreiben (ein falscher Platzhalter wuerde denselben stillen Absturz
     * nur verschieben, nicht verhindern).
     */
    private fun onnxMetadaten(): List<Pair<String, String>> =
        onnxMetadatenAus(File(dir, "model.onnx.json").readText())

    /**
     * Kodiert einen Eintrag als `StringStringEntryProto`, eingepackt als
     * ModelProto-Feld 14 (wire type 2): `0x72 <len> 0x0A <len(key)> key 0x12
     * <len(value)> value`. Alle Schluessel/Werte hier sind kurz genug, dass
     * die Laenge in ein einzelnes Byte passt (< 128) -- eine Varint-Kodierung
     * ist darum nicht noetig, das `require` ist nur die Absicherung dagegen.
     */
    private fun kodiereMetadataEintrag(schluessel: String, wert: String): ByteArray {
        val k = schluessel.toByteArray(Charsets.UTF_8)
        val v = wert.toByteArray(Charsets.UTF_8)
        require(k.size < 128) { "Schluessel zu lang fuer Ein-Byte-Laenge: $schluessel" }
        require(v.size < 128) { "Wert zu lang fuer Ein-Byte-Laenge: $wert" }
        val eintrag = byteArrayOf(0x0A, k.size.toByte()) + k + byteArrayOf(0x12, v.size.toByte()) + v
        require(eintrag.size < 128) { "Eintrag zu lang fuer Ein-Byte-Laenge: $schluessel" }
        return byteArrayOf(0x72, eintrag.size.toByte()) + eintrag
    }

    /**
     * Rueckfall ohne [SPRACHDATEN_ZIP] im Ordner: die espeak-ng-Daten aus der
     * sherpa-onnx-Release laden und entpacken (oeffentliche Daten, nichts
     * Privates). Bereits vorhandene Daten bleiben.
     */
    private fun ladeEspeakNgData() {
        if (File(dir, "espeak-ng-data/phontab").length() > 0) return
        val entpacktTemp = File(dir, "espeak-ng-data.part")
        val request = Request.Builder().url(ESPEAK_NG_DATA_ZIP).build()
        client.newCall(request).execute().use { r ->
            Log.i(TAG, "ladeEspeakNgData: http-status=${r.code}")
            check(r.isSuccessful) { "Download fehlgeschlagen: $ESPEAK_NG_DATA_ZIP (${r.code})" }
            val body = r.body ?: error("Leere Antwort: $ESPEAK_NG_DATA_ZIP")
            entpacke(body.byteStream(), entpacktTemp)
        }
        check(File(entpacktTemp, "phontab").length() > 0) { "espeak-Daten unvollstaendig" }
        val ziel = File(dir, "espeak-ng-data")
        ziel.deleteRecursively()
        check(entpacktTemp.renameTo(ziel)) { "Umbenennen fehlgeschlagen: $ziel" }
    }

    /**
     * Entpackt ein espeak-ng-data-Zip nach [ziel]. Der erste Pfadteil im
     * Archiv ist "espeak-ng-data/" selbst und wird durch [ziel] ersetzt.
     * Eintraege, die aus [ziel] herausfuehren wuerden, brechen ab.
     */
    private fun entpacke(quelle: InputStream, ziel: File) {
        ziel.deleteRecursively()
        ziel.mkdirs()
        val wurzel = ziel.canonicalPath + File.separator
        ZipInputStream(quelle).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val relativ = entry.name.substringAfter('/', missingDelimiterValue = "")
                if (relativ.isNotEmpty()) {
                    val datei = File(ziel, relativ)
                    check(datei.canonicalPath.startsWith(wurzel)) { "Unerlaubter Pfad im Zip: ${entry.name}" }
                    if (entry.isDirectory) {
                        datei.mkdirs()
                    } else {
                        datei.parentFile?.mkdirs()
                        datei.outputStream().use { out -> zip.copyTo(out) }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }

    private companion object {
        const val TAG = "JarvisVoice"
        const val ESPEAK_NG_DATA_ZIP =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/espeak-ng-data.zip"
    }
}
